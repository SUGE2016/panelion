package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.HandlerDescriptor;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter.Prepared;
import com.cloume.maps.flexibleKanban.model.client.*;
import com.cloume.maps.flexibleKanban.security.AccessTokenDenylist;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import jakarta.annotation.PostConstruct;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ScopedWorkflowService implements PublishedReplyPolicy.Resources {
    private final AppAccess access;
    private final HandlerRegistry handlers;
    private final AppClientRepository apps;
    private final PageClientRepository pages;
    private final PageRouteClientRepository bindings;
    private final PanelForPageClientRepository panels;
    private final PanelWidgetRelationClientRepository widgets;
    private final UserRepository users;
    private final JwtUtil jwt;
    private final AccessTokenDenylist denylist;
    private final JdbcTemplate jdbc;
    private final JdbcReplyStore store;
    final ReplyRouter router;
    private final ExecutionControl control;
    private final ObjectMapper canonical =
            new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    public ScopedWorkflowService(
            AppAccess access,
            HandlerRegistry handlers,
            AppClientRepository apps,
            PageClientRepository pages,
            PageRouteClientRepository bindings,
            PanelForPageClientRepository panels,
            PanelWidgetRelationClientRepository widgets,
            UserRepository users,
            JwtUtil jwt,
            AccessTokenDenylist denylist,
            JdbcTemplate jdbc,
            JdbcReplyStore store) {
        this.access = access;
        this.handlers = handlers;
        this.apps = apps;
        this.pages = pages;
        this.bindings = bindings;
        this.panels = panels;
        this.widgets = widgets;
        this.users = users;
        this.jwt = jwt;
        this.denylist = denylist;
        this.jdbc = jdbc;
        this.store = store;
        router =
                new ReplyRouter(
                        store,
                        new PublishedReplyPolicy(this),
                        (identity, subscription, frame) -> {},
                        Clock.systemUTC());
        control = new ExecutionControl(store, router, this::resolve);
    }

    @PostConstruct
    public void initialize() {
        store.initialize();
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS workflow_subscription (id VARCHAR(128) PRIMARY KEY,"
                    + " subject VARCHAR(128) NOT NULL, session_key VARCHAR(256) NOT NULL, app_id"
                    + " VARCHAR(128) NOT NULL, page_id VARCHAR(128) NOT NULL, revision VARCHAR(128)"
                    + " NOT NULL, expires_at BIGINT NOT NULL, revoked INTEGER NOT NULL DEFAULT 0)");
    }

    public Identity identity(String authorization) {
        String token = AuthTokenService.stripBearer(authorization);
        return new Identity(access.current().getName(), jwt.revokeKey(token));
    }

    public Subscription subscribe(String authorization, String appId, String pageId) {
        Identity actor = identity(authorization);
        String revision = revision(appId);
        Target target = new Target(appId, pageId, "_page", revision);
        if (!allowed(actor, target, "read")) AppAccess.deny();
        Instant expiry =
                jwt.parseSigned(AuthTokenService.stripBearer(authorization))
                        .getExpirationTime()
                        .toInstant();
        if (expiry.isAfter(Instant.now().plusSeconds(3600)))
            expiry = Instant.now().plusSeconds(3600);
        Subscription sub = new Subscription(UUID.randomUUID().toString(), actor, target, expiry);
        jdbc.update(
                "INSERT INTO"
                    + " workflow_subscription(id,subject,session_key,app_id,page_id,revision,expires_at)"
                    + " VALUES(?,?,?,?,?,?,?)",
                sub.id(),
                actor.subject(),
                actor.sessionId(),
                appId,
                pageId,
                revision,
                expiry.toEpochMilli());
        return sub;
    }

    public Subscription subscription(Identity actor, String id) {
        List<Subscription> rows =
                jdbc.query(
                        "SELECT * FROM workflow_subscription WHERE id=?",
                        (rs, n) ->
                                new Subscription(
                                        rs.getString("id"),
                                        new Identity(
                                                rs.getString("subject"),
                                                rs.getString("session_key")),
                                        new Target(
                                                rs.getString("app_id"),
                                                rs.getString("page_id"),
                                                "_page",
                                                rs.getString("revision")),
                                        Instant.ofEpochMilli(rs.getLong("expires_at"))),
                        id);
        if (rows.size() != 1
                || !active(actor, rows.get(0))
                || !allowed(actor, rows.get(0).page(), "read")) AppAccess.deny();
        return rows.get(0);
    }

    public void close(Identity actor, String id) {
        Subscription sub = subscription(actor, id);
        jdbc.update("UPDATE workflow_subscription SET revoked=1 WHERE id=?", sub.id());
    }

    public String revision(String appId) {
        AppClient app =
                apps.findById(appId)
                        .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "App unavailable"));
        if (Boolean.TRUE.equals(app.getIsRemoved())
                || !Boolean.TRUE.equals(app.getIsRelease())
                || app.getReleaseVersion() == null)
            throw error(HttpStatus.CONFLICT, "Publish and enable the App first");
        return app.getReleaseVersion().toString();
    }

    @Override
    public boolean allowed(Identity actor, Target target, String operation) {
        if (denylist.isRevoked(actor.sessionId()) || users.findByUserName(actor.subject()) == null)
            return false;
        if (!"admin".equals(actor.subject())
                && !access.allowsPage(
                        actor.subject(),
                        target.appId(),
                        target.pageId(),
                        AppAccess.Operation.valueOf(operation))) return false;
        try {
            if (!revision(target.appId()).equals(target.revision())) return false;
        } catch (ResponseStatusException unavailable) {
            return false;
        }
        MapsPageClient page = pages.findById(target.pageId()).orElse(null);
        if (page == null
                || Boolean.TRUE.equals(page.getIsRemoved())
                || Boolean.TRUE.equals(page.getDisabled())
                || !target.appId().equals(page.getAppId())) return false;
        return target.widgetId().equals("_page") || hasWidget(target.pageId(), target.widgetId());
    }

    private Set<String> audience(Target source, JSONObject config) {
        return switch (WorkflowSchema.delivery(config)) {
            case "page" -> Set.of(source.pageId());
            case "broadcast" -> config.getJSONObject("broadcastTargets").keySet();
            default -> Set.of();
        };
    }

    private boolean maySend(Identity actor, Target source, JSONObject config) {
        String mode = WorkflowSchema.delivery(config);
        if ("reply".equals(mode)) return true;
        if (!access.controlled()
                || !access.allows(
                        actor.subject(),
                        source.appId(),
                        "page".equals(mode)
                                ? AppAccess.Operation.pageSend
                                : AppAccess.Operation.broadcast)) return false;
        if ("broadcast".equals(mode)) {
            for (String page : audience(source, config)) {
                if (page.equals(source.pageId())
                        || !allowed(
                                actor,
                                new Target(source.appId(), page, "_page", source.revision()),
                                "read")) return false;
                for (Object widget :
                        config.getJSONObject("broadcastTargets").getJSONObject(page).values())
                    if (!hasWidget(page, (String) widget)) return false;
            }
        }
        return true;
    }

    boolean openChannel(Subscription sub) {
        if (!access.controlled()) return false;
        for (var binding : bindings.findAllByAppId(sub.page().appId())) {
            if (Boolean.TRUE.equals(binding.getIsRemoved())
                    || Boolean.FALSE.equals(binding.getEnabled())) continue;
            var config = JSON.parseObject(binding.getDataString());
            String mode = WorkflowSchema.delivery(config);
            if (("page".equals(mode) && sub.page().pageId().equals(binding.getFromPageId()))
                    || ("broadcast".equals(mode)
                            && config.getJSONObject("broadcastTargets")
                                    .containsKey(sub.page().pageId()))) {
                jdbc.update(
                        "INSERT INTO workflow_channel(subscription_id,last_offset) VALUES(?,0)",
                        sub.id());
                return true;
            }
        }
        return false;
    }

    // Shared readers receive only the published output. Never expose owner/session IDs,
    // callback capabilities or a handle with which to control the sender's execution.
    Map<String, Object> deliveries(Identity actor, String subscriptionId, long after) {
        if (after < 0) throw error(HttpStatus.BAD_REQUEST, "Invalid offset");
        var sub = subscription(actor, subscriptionId);
        if (!access.controlled()) AppAccess.deny();
        List<Map<String, Object>> items = new ArrayList<>();
        for (var row : store.inbox(sub.id(), after)) {
            after = row.offset();
            var context = row.context();
            if (!context.source().appId().equals(sub.page().appId())
                    || !context.source().revision().equals(sub.page().revision())
                    || !active(context.identity(), context.subscription())
                    || publishedBinding(context) == null) continue;
            var binding = bindings.findById(context.bindingId()).orElse(null);
            if (binding == null) continue;
            var config = JSON.parseObject(binding.getDataString());
            String page = sub.page().pageId();
            if (!audience(context.source(), config).contains(page)) continue;
            var outputs =
                    "page".equals(WorkflowSchema.delivery(config))
                            ? config.getJSONObject("outputs")
                            : config.getJSONObject("broadcastTargets").getJSONObject(page);
            var target =
                    new Target(
                            sub.page().appId(),
                            page,
                            outputs.getString(row.result().output()),
                            sub.page().revision());
            if (!allowed(actor, target, "read")) continue;
            items.add(Map.of("offset", after, "target", target, "result", row.result()));
        }
        return Map.of("after", after, "items", items);
    }

    private boolean hasWidget(String pageId, String widgetId) {
        for (PanelForPageClient panel : panels.findAllByPageIdAndIsRemovedFalse(pageId)) {
            for (PanelWidgetRelationClient widget : widgets.findAllByPanelId(panel.getId())) {
                if (!Boolean.TRUE.equals(widget.getIsRemoved()) && widgetId.equals(widget.getId()))
                    return true;
            }
        }
        return false;
    }

    @Override
    public boolean active(Identity actor, Subscription sub) {
        if (!actor.equals(sub.identity())
                || !Instant.now().isBefore(sub.expiresAt())
                || denylist.isRevoked(actor.sessionId())) return false;
        Integer count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM workflow_subscription WHERE id=? AND subject=? AND"
                                + " session_key=? AND app_id=? AND page_id=? AND revision=? AND"
                                + " revoked=0 AND expires_at>?",
                        Integer.class,
                        sub.id(),
                        actor.subject(),
                        actor.sessionId(),
                        sub.page().appId(),
                        sub.page().pageId(),
                        sub.page().revision(),
                        System.currentTimeMillis());
        return count != null && count == 1;
    }

    @Override
    public PublishedReplyPolicy.Binding publishedBinding(RequestContext context) {
        // Recheck the original grant without contacting a provider inside the callback transaction.
        var binding = bindings.findById(context.bindingId()).orElse(null);
        if (binding == null
                || binding.getHandler() == null
                || !access.handlerScope(context.source().appId())
                        .allows(
                                Objects.requireNonNullElse(
                                        context.handlerGrant(), binding.getHandler()))) return null;
        return publishedBinding(
                context.identity(), context.source(), binding, context.bindingRevision());
    }

    private PublishedReplyPolicy.Binding publishedBinding(
            Identity actor, Target source, PageRouteClient binding, String bindingRevision) {
        if (!allowed(actor, source, "execute")) return null;
        if (Boolean.TRUE.equals(binding.getIsRemoved())
                || Boolean.FALSE.equals(binding.getEnabled())
                || binding.getHandler() == null
                || !source.appId().equals(binding.getAppId())
                || !source.pageId().equals(binding.getFromPageId())
                || !source.widgetId().equals(binding.getWidgetId())
                || !bindingRevision.equals(source.revision() + ":" + binding.getId())) return null;
        JSONObject data = JSON.parseObject(binding.getDataString());
        if (!maySend(actor, source, data)) return null;
        JSONObject outputs = data == null ? null : data.getJSONObject("outputs");
        if (outputs == null || outputs.isEmpty() || outputs.size() > 64) return null;
        Map<String, Target> targets = new HashMap<>();
        for (String name : outputs.keySet()) {
            String widget = outputs.getString(name);
            if (!hasWidget(source.pageId(), widget)) return null;
            targets.put(
                    name, new Target(source.appId(), source.pageId(), widget, source.revision()));
        }
        return new PublishedReplyPolicy.Binding(
                binding.getId(), binding.getEventName(), bindingRevision, source, targets);
    }

    @Override
    public boolean validOutput(PublishedReplyPolicy.Binding binding, String output, String json) {
        // Validate against the published contract; legacy bindings still accept JSON objects.
        try {
            JSONObject config =
                    JSON.parseObject(bindings.findById(binding.id()).orElseThrow().getDataString());
            WorkflowSchema.contract(config);
            JSONObject schemas = config == null ? null : config.getJSONObject("outputSchemas");
            return WorkflowSchema.accepts(
                    schemas == null ? null : schemas.get(output), JSON.parse(json));
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    public record Start(
            String subscriptionId, String bindingId, String clientRequestId, JSONObject data) {}

    public Map<String, Object> start(Identity actor, Start input) {
        requireId(input.clientRequestId());
        Subscription sub = subscription(actor, input.subscriptionId());
        PageRouteClient binding =
                bindings.findById(input.bindingId())
                        .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Binding unavailable"));
        Target source =
                new Target(
                        sub.page().appId(),
                        sub.page().pageId(),
                        binding.getWidgetId(),
                        sub.page().revision());
        String bindingRevision = source.revision() + ":" + binding.getId();
        PublishedReplyPolicy.Binding resolved =
                publishedBinding(actor, source, binding, bindingRevision);
        if (resolved == null) AppAccess.deny();
        JSONObject config = JSON.parseObject(binding.getDataString());
        WorkflowSchema.contract(config);
        JSONObject data = input.data() == null ? new JSONObject() : input.data();
        if (!WorkflowSchema.accepts(config == null ? null : config.get("inputSchema"), data))
            throw error(HttpStatus.UNPROCESSABLE_ENTITY, "Input does not match published Schema");
        String serialized;
        try {
            serialized = canonical.writeValueAsString(data);
        } catch (java.io.IOException ex) {
            throw error(HttpStatus.BAD_REQUEST, "Invalid input");
        }
        if (serialized.getBytes(StandardCharsets.UTF_8).length > 65536)
            throw error(HttpStatus.PAYLOAD_TOO_LARGE, "Input too large");
        String requestId = hash(actor.subject() + "\n" + sub.id() + "\n" + input.clientRequestId());
        String fingerprint = hash(binding.getId() + "\n" + bindingRevision + "\n" + serialized);
        RequestContext previous = store.findRequest(requestId);
        var scope = access.handlerScope(source.appId());
        if (previous != null) {
            scope.require(
                    Objects.requireNonNullElse(previous.handlerGrant(), binding.getHandler()));
            if (!previous.inputDigest().equals(fingerprint))
                throw error(HttpStatus.CONFLICT, "Idempotency key reused with different input");
            return receipt(previous);
        }
        var catalog = handlers.catalog();
        var handler = catalog.require(scope, binding.getHandler());
        var prepared = catalog.prepare(handler, config);
        Instant deadline = Instant.now().plusSeconds(300);
        if (deadline.isAfter(sub.expiresAt())) deadline = sub.expiresAt();
        RequestContext context =
                new RequestContext(
                        requestId,
                        UUID.randomUUID().toString(),
                        actor,
                        sub,
                        source,
                        binding.getId(),
                        binding.getEventName(),
                        bindingRevision,
                        resolved.outputs(),
                        deadline,
                        fingerprint,
                        catalog.grant(scope, handler));
        router.checkStart(context);
        try {
            store.enqueue(
                    context,
                    prepared.identity(),
                    destination(handler, prepared),
                    serialized,
                    audience(source, config));
        } catch (ReplyRouter.Rejected conflict) {
            if (conflict.code() != ReplyRouter.Code.CONFLICT) throw conflict;
            previous = store.findRequest(requestId);
            if (previous != null && previous.inputDigest().equals(fingerprint))
                return receipt(previous);
            throw conflict;
        }
        dispatch(context, prepared, data);
        return receipt(context);
    }

    private static String destination(HandlerDescriptor handler, Prepared prepared) {
        return hash(
                String.join(
                        "\n",
                        handler.getId(),
                        handler.getQualifiedName(),
                        handler.executionTarget(),
                        prepared.identity(),
                        prepared.control().destination()));
    }

    private Prepared resolve(RequestContext context, String destination) {
        router.checkStart(context);
        var binding =
                bindings.findById(context.bindingId())
                        .orElseThrow(() -> new ReplyRouter.Rejected(ReplyRouter.Code.FORBIDDEN));
        var catalog = handlers.catalog();
        var handler =
                catalog.require(
                        access.handlerScope(context.source().appId()), binding.getHandler());
        var prepared = catalog.prepare(handler, JSON.parseObject(binding.getDataString()));
        if (!destination(handler, prepared).equals(destination))
            throw new ReplyRouter.Rejected(ReplyRouter.Code.CONFLICT);
        return prepared;
    }

    // Claim once before network I/O. A crash after claiming is ambiguous and must never cause
    // another send.
    private void dispatch(RequestContext context, Prepared prepared, JSONObject data) {
        String id = context.executionId();
        var dispatch = router.ticket(id);
        boolean claimed =
                store.change(
                        id,
                        (tx, db) -> {
                            if (tx.revoked() || tx.stopped()) return false;
                            router.checkStart(context);
                            if (db.update("DELETE FROM workflow_pending WHERE execution_id=?", id)
                                    != 1) return false;
                            db.update(
                                    "UPDATE workflow_reply_execution SET capability_hash=? WHERE"
                                            + " execution_id=?",
                                    dispatch.capabilityHash(),
                                    id);
                            db.update(
                                    "UPDATE workflow_control SET claimed_at=? WHERE execution_id=?",
                                    System.currentTimeMillis(),
                                    id);
                            db.update(
                                    "UPDATE workflow_dispatch SET state='dispatching' WHERE"
                                            + " execution_id=?",
                                    id);
                            return true;
                        });
        if (!claimed) return;
        try {
            prepared.dispatch()
                    .send(
                            context,
                            data,
                            dispatch,
                            result ->
                                    router.accept(
                                            context.executionId(),
                                            prepared.identity(),
                                            dispatch.capability(),
                                            result));
            finishDispatch(id, "accepted");
        } catch (ReplyRouter.Rejected invalid) {
            finishDispatch(id, "error:" + invalid.code());
            throw invalid;
        } catch (ResponseStatusException rejected) {
            finishDispatch(id, "rejected");
            throw rejected;
        } catch (RuntimeException failed) {
            finishDispatch(id, "unknown");
        }
    }

    private void finishDispatch(String id, String state) {
        jdbc.update(
                "UPDATE workflow_dispatch SET state=? WHERE execution_id=? AND state='dispatching'",
                state,
                id);
    }

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(ScopedWorkflowService.class);
    private final AtomicBoolean recovering = new AtomicBoolean();

    @Scheduled(initialDelay = 3000, fixedDelay = 10000)
    public void recoverPending() {
        if (!recovering.compareAndSet(false, true)) return;
        // Do not block SSE polling while an engine is unavailable.
        CompletableFuture.runAsync(
                () -> {
                    try {
                        var ids =
                                jdbc.queryForList(
                                        "SELECT execution_id FROM workflow_pending WHERE due_at<=?"
                                                + " ORDER BY due_at LIMIT 16",
                                        String.class,
                                        System.currentTimeMillis());
                        for (String id : ids) {
                            try {
                                recover(id);
                            } catch (RuntimeException unavailable) {
                                // One bad entry must not starve the rest of the queue or log its
                                // payload.
                                jdbc.update(
                                        "UPDATE workflow_pending SET due_at=? WHERE execution_id=?",
                                        System.currentTimeMillis() + 15000,
                                        id);
                                log.warn("Workflow recovery deferred for execution {}", id);
                            }
                        }
                    } catch (RuntimeException unavailable) {
                        log.warn("Workflow recovery scan unavailable");
                    } finally {
                        recovering.set(false);
                    }
                });
    }

    private void recover(String id) {
        record Pending(RequestContext context, String destination, String payload) {}
        var entries =
                store.change(
                        id,
                        (tx, db) ->
                                db.query(
                                        "SELECT c.destination,p.payload FROM workflow_pending p"
                                                + " JOIN workflow_control c ON"
                                                + " c.execution_id=p.execution_id WHERE"
                                                + " p.execution_id=?",
                                        (rs, n) ->
                                                new Pending(
                                                        tx.execution().context(),
                                                        rs.getString(1),
                                                        rs.getString(2)),
                                        id));
        if (entries.isEmpty()) return;
        var item = entries.get(0);
        var context = item.context();
        try {
            if (!hash(context.bindingId()
                            + "\n"
                            + context.bindingRevision()
                            + "\n"
                            + item.payload())
                    .equals(context.inputDigest()))
                throw new ReplyRouter.Rejected(ReplyRouter.Code.CONFLICT);
            var prepared = resolve(context, item.destination());
            dispatch(context, prepared, JSON.parseObject(item.payload()));
        } catch (ReplyRouter.Rejected | ResponseStatusException rejected) {
            boolean temporary =
                    rejected instanceof ResponseStatusException http
                            && (http.getStatusCode().is5xxServerError()
                                    || http.getStatusCode().value() == 404);
            store.change(
                    id,
                    (tx, db) -> {
                        if (temporary)
                            db.update(
                                    "UPDATE workflow_pending SET due_at=? WHERE execution_id=?",
                                    System.currentTimeMillis() + 15000,
                                    id);
                        else if (db.update("DELETE FROM workflow_pending WHERE execution_id=?", id)
                                == 1)
                            db.update(
                                    "UPDATE workflow_dispatch SET state=? WHERE execution_id=?",
                                    rejected instanceof ReplyRouter.Rejected error
                                            ? "error:" + error.code()
                                            : "rejected",
                                    id);
                        return null;
                    });
        }
    }

    public Map<String, Object> lookup(Identity actor, String subscription, String clientRequest) {
        requireId(clientRequest);
        subscription(actor, subscription);
        var context =
                store.findRequest(
                        hash(actor.subject() + "\n" + subscription + "\n" + clientRequest));
        if (context == null) throw new ReplyRouter.Rejected(ReplyRouter.Code.NOT_FOUND);
        return status(actor, subscription, context.executionId());
    }

    public Map<String, Object> status(Identity actor, String subscription, String execution) {
        return control.status(actor, subscription, execution);
    }

    public Map<String, Object> verify(Identity actor, String subscription, String execution) {
        return control.verify(actor, subscription, execution);
    }

    public Map<String, Object> cancel(
            Identity actor, String subscription, String execution, boolean deliveryOnly) {
        return control.cancel(actor, subscription, execution, deliveryOnly);
    }

    private Map<String, Object> receipt(RequestContext context) {
        String state = ExecutionControl.state(jdbc, context.executionId()).dispatch();
        if (state.startsWith("error:"))
            throw new ReplyRouter.Rejected(ReplyRouter.Code.valueOf(state.substring(6)));
        if (state.equals("rejected"))
            throw error(HttpStatus.CONFLICT, "Workflow deployment changed; verify and republish");
        return Map.of(
                "requestId",
                context.requestId(),
                "executionId",
                context.executionId(),
                "state",
                state,
                "subscriptionId",
                context.subscription().id(),
                "deadline",
                context.deadline().toString());
    }

    public List<ReplyRouter.Frame> results(
            Identity actor, String subscription, String execution, long after) {
        return router.replay(actor, subscription, execution, after, 100);
    }

    List<ReplyRouter.Frame> live(
            Identity actor, String subscription, String execution, long after) {
        return router.replay(actor, subscription, execution, after, 100, true);
    }

    public ReplyRouter.Frame callback(String execution, String key, ReplyRouter.Result result) {
        return router.accept(execution, access.current().getName(), key, result);
    }

    private static String hash(String text) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static ResponseStatusException error(HttpStatus code, String text) {
        return new ResponseStatusException(code, text);
    }
}

package com.cloume.maps.flexibleKanban.workflow.routing;

import static com.cloume.maps.flexibleKanban.workflow.routing.RequestContext.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.client.*;
import com.cloume.maps.flexibleKanban.security.AccessTokenDenylist;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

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
    private final RestTemplate http;
    private final ObjectMapper canonical =
            new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    @Value("${kanban.workflow.routing.engine-user:nodered}")
    private String engineUser;

    @Value("${kanban.workflow.nodered.start-url:}")
    private String startUrl;

    @Value("${kanban.workflow.nodered.token:}")
    private String startToken;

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
        var factory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory() {
                    @Override
                    protected void prepareConnection(
                            java.net.HttpURLConnection connection, String method)
                            throws java.io.IOException {
                        super.prepareConnection(connection, method);
                        connection.setInstanceFollowRedirects(false);
                    }
                };
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        this.http = new RestTemplate(factory);
        this.store = store;
        router =
                new ReplyRouter(
                        store,
                        new PublishedReplyPolicy(this),
                        (identity, subscription, frame) -> {},
                        Clock.systemUTC());
    }

    @PostConstruct
    public void initialize() {
        store.initialize();
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS workflow_subscription (id VARCHAR(128) PRIMARY KEY,"
                    + " subject VARCHAR(128) NOT NULL, session_key VARCHAR(256) NOT NULL, app_id"
                    + " VARCHAR(128) NOT NULL, page_id VARCHAR(128) NOT NULL, revision VARCHAR(128)"
                    + " NOT NULL, expires_at BIGINT NOT NULL, revoked INTEGER NOT NULL DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS workflow_dispatch (execution_id VARCHAR(128) PRIMARY"
                        + " KEY, state VARCHAR(32) NOT NULL)");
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
        if (rows.size() != 1 || !active(actor, rows.get(0))) AppAccess.deny();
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
                && !access.allows(
                        actor.subject(), target.appId(), AppAccess.Operation.valueOf(operation)))
            return false;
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
        if (!"workflow".equals(handler.getExec()))
            throw error(HttpStatus.NOT_FOUND, "Workflow handler unavailable");
        if (startUrl == null || startUrl.isBlank() || users.findByUserName(engineUser) == null)
            throw error(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Configure workflow endpoint and engine account");
        URI uri = URI.create(startUrl);
        if (!Set.of("http", "https").contains(uri.getScheme())
                || uri.getUserInfo() != null
                || uri.getRawQuery() != null
                || uri.getFragment() != null)
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "Invalid configured workflow endpoint");
        String workflowRevision = config == null ? null : config.getString("workflowRevision");
        if (workflowRevision != null) {
            HttpHeaders manifestHeaders = new HttpHeaders();
            if (startToken != null && !startToken.isBlank())
                manifestHeaders.setBearerAuth(startToken);
            String actual;
            try {
                String manifestUrl =
                        startUrl
                                + "/manifest?handler="
                                + java.net.URLEncoder.encode(
                                        handler.executionTarget(), StandardCharsets.UTF_8);
                JSONObject manifest =
                        http.execute(
                                manifestUrl,
                                HttpMethod.GET,
                                request -> request.getHeaders().putAll(manifestHeaders),
                                response -> {
                                    if (!response.getStatusCode().is2xxSuccessful())
                                        throw new java.io.IOException("Manifest unavailable");
                                    byte[] bytes = response.getBody().readNBytes(4097);
                                    if (bytes.length > 4096)
                                        throw new java.io.IOException("Manifest too large");
                                    return JSON.parseObject(
                                            new String(bytes, StandardCharsets.UTF_8));
                                });
                actual = manifest.getString("revision");
            } catch (RuntimeException unavailable) {
                throw error(HttpStatus.SERVICE_UNAVAILABLE, "Workflow manifest unavailable");
            }
            if (!workflowRevision.equals(actual))
                throw error(
                        HttpStatus.CONFLICT, "Workflow deployment changed; verify and republish");
        }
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
        ReplyRouter.Dispatch dispatch;
        try {
            // Only the winner of the unique request_id insert may dispatch. Both engine
            // calls must remain independent of other requests, including slow manifests.
            dispatch = router.register(context, engineUser);
        } catch (ReplyRouter.Rejected conflict) {
            if (conflict.code() != ReplyRouter.Code.CONFLICT) throw conflict;
            previous = store.findRequest(requestId);
            if (previous != null && previous.inputDigest().equals(fingerprint))
                return receipt(previous);
            throw conflict;
        }
        jdbc.update(
                "INSERT INTO workflow_dispatch(execution_id,state) VALUES(?,?)",
                context.executionId(),
                "dispatching");
        JSONObject payload = new JSONObject();
        payload.put("contractVersion", "2");
        payload.put("workflowRevision", workflowRevision);
        payload.put("handler", handler.executionTarget());
        payload.put(
                "source",
                Map.of(
                        "appId",
                        source.appId(),
                        "pageId",
                        source.pageId(),
                        "widgetId",
                        source.widgetId(),
                        "revision",
                        source.revision(),
                        "bindingId",
                        binding.getId()));
        payload.put("executionId", context.executionId());
        payload.put("requestId", context.requestId());
        payload.put("data", data);
        payload.put("callbackKey", dispatch.capability());
        payload.put("outputs", resolved.outputs().keySet());
        payload.put("deadline", context.deadline().toString());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (startToken != null && !startToken.isBlank()) headers.setBearerAuth(startToken);
        try {
            http.postForEntity(
                    startUrl, new HttpEntity<>(payload.toJSONString(), headers), String.class);
            jdbc.update(
                    "UPDATE workflow_dispatch SET state='accepted' WHERE execution_id=?",
                    context.executionId());
        } catch (org.springframework.web.client.HttpClientErrorException.Conflict drift) {
            jdbc.update(
                    "UPDATE workflow_dispatch SET state='rejected' WHERE execution_id=?",
                    context.executionId());
            throw error(HttpStatus.CONFLICT, "Workflow deployment changed; verify and republish");
        } catch (RuntimeException failed) {
            jdbc.update(
                    "UPDATE workflow_dispatch SET state='unknown' WHERE execution_id=?",
                    context.executionId());
        }
        return receipt(context);
    }

    private Map<String, Object> receipt(RequestContext context) {
        List<String> states =
                jdbc.queryForList(
                        "SELECT state FROM workflow_dispatch WHERE execution_id=?",
                        String.class,
                        context.executionId());
        String state = states.size() == 1 ? states.get(0) : "unknown";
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

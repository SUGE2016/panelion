package com.cloume.maps.flexibleKanban.service.Impl;

import static com.cloume.maps.flexibleKanban.service.Impl.WorkflowDrafts.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.workflow.routing.WorkflowSchema;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/v2/workflow")
@RequiredArgsConstructor
public class WorkflowReleaseController {
    private final WorkflowDrafts drafts;
    private final HandlerRegistry handlers;
    private final AppAccess access;
    private final WorkflowReleaseRepository releases;
    private final AppRepository apps;
    private final AppServiceImpl publisher;
    private final TransactionTemplate transactions;
    private final EntityManager em;
    private final ReleaseApprovals approvals;

    public record Decision(
            String appId,
            String approvalId,
            String expectedRevision,
            String validationDigest,
            Boolean approved)
            implements DraftCommand {}

    @GetMapping("/approvals")
    public Map<String, Object> approval(
            @RequestParam("app-id") String app, @RequestParam("approval-id") String id) {
        return approvals.read(app, id);
    }

    @PostMapping("/approvals")
    public Map<String, Object> decide(@RequestBody Decision input) {
        return approvals.decide(input);
    }

    public record Command(
            String appId,
            String expectedRevision,
            Integer previousPublishedRevision,
            String validationDigest,
            String idempotencyKey)
            implements DraftCommand {}

    private record Plan(
            Draft draft,
            AppAccess.HandlerScope scope,
            Map<String, String> contracts,
            String dependencies,
            String validationDigest) {}

    @GetMapping("/releases")
    public List<WorkflowReleaseRepository.Receipt> history(
            @RequestParam("app-id") String appId, @RequestParam(defaultValue = "0") int cursor) {
        drafts.editor(appId);
        if (cursor < 0 || cursor > 100000) throw invalid();
        return releases.findByAppIdOrderByReleaseVersionDesc(appId, PageRequest.of(cursor, 50));
    }

    @PostMapping("/validations")
    public Map<String, Object> validate(@RequestBody Command input) {
        var plan = prepare(input);
        return Map.of(
                "appId",
                input.appId(),
                "revision",
                input.expectedRevision(),
                "validationDigest",
                plan.validationDigest(),
                "status",
                "validated");
    }

    private Draft restore(WorkflowRelease release) {
        try {
            return JSON_FIELDS.readValue(release.getSnapshot(), Draft.class);
        } catch (java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Incompatible snapshot");
        }
    }

    private Plan prepare(Command input) {
        if (input.appId() == null || input.expectedRevision() == null) throw invalid();
        Draft live = drafts.load(input.appId());
        access.require(input.appId(), AppAccess.Operation.edit);
        if (!live.revision().equals(input.expectedRevision())) throw stale();
        Integer target = input.previousPublishedRevision();
        var history =
                target == null
                        ? null
                        : releases.findByAppIdAndReleaseVersion(input.appId(), target)
                                .orElseThrow(WorkflowDrafts::missing);
        Draft draft = history == null ? live : restore(history);
        if (history != null) {
            for (var w : draft.widgets().values()) checkDependency(Widget.class, w);
            for (var theme : draft.themes().values()) checkDependency(Theme.class, theme);
        }
        var scope = access.handlerScope(input.appId());
        if (draft.app().getHomeUrl() != null && !draft.app().getHomeUrl().isBlank())
            draft.page(draft.app().getHomeUrl());
        var contracts = new TreeMap<String, String>();
        var dependencies = new TreeMap<String, Object>();
        HandlerRegistry.Catalog catalog = null;
        for (var page : draft.pages()) {
            if (!active(page)) continue;
            var ports = draft.ports(page.getId(), scope);
            for (var row : draft.rows(page.getId()))
                if (!active(draft.widgets().get(row.getWidgetId()))) throw invalid();
            for (var route : draft.routes()) {
                if (!active(route) || !page.getId().equals(route.getPageId())) continue;
                if (Boolean.FALSE.equals(route.getEnabled())) {
                    WorkflowSchema.contract(JSON.parseObject(route.getDataString()));
                    continue;
                }
                if (catalog == null) catalog = handlers.catalog();
                var handler = catalog.require(scope, route.getHandler());
                JSONObject config = contract(ports, route, handler);
                var identity = handler.contractIdentity();
                identity.put("target", handler.executionTarget());
                identity.put("source", handler.getSource());
                if ("workflow".equals(handler.getSource()) || handler.requiresScopedDispatch()) {
                    if (!config.containsKey("workflowRevision")) throw invalid();
                    var prepared = catalog.prepare(handler, config);
                    identity.put("destination", prepared.control().destination());
                    identity.put("engineUser", prepared.identity());
                }
                ports.checkTargets(route, config);
                if ("broadcast".equals(WorkflowSchema.delivery(config))) {
                    var targets = config.getJSONObject("broadcastTargets");
                    for (String id : targets.keySet()) {
                        if (id.equals(page.getId())
                                || Boolean.TRUE.equals(draft.page(id).getDisabled()))
                            throw invalid();
                        draft.ports(id, scope).checkOutputs(targets.getJSONObject(id));
                    }
                }
                if (handler.hasContract()) contracts.put(route.getId(), config.toJSONString());
                dependencies.put(route.getId(), List.of(identity, config));
            }
        }
        String dependencyHash = digest(dependencies);
        if (history != null && !history.getDependencyHash().equals(dependencyHash))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Workflow dependencies changed");
        var validation =
                digest(
                        List.of(
                                input.appId(),
                                input.expectedRevision(),
                                Objects.toString(target, "publish"),
                                draft.revision(),
                                dependencyHash));
        return new Plan(draft, scope, contracts, dependencyHash, validation);
    }

    @PostMapping("/releases")
    public Map<String, Object> publish(@RequestBody Command input) {
        if (input.previousPublishedRevision() != null) throw invalid();
        return apply(input, "publish");
    }

    @PostMapping("/rollbacks")
    public Map<String, Object> rollback(@RequestBody Command input) {
        if (input.previousPublishedRevision() == null) throw invalid();
        return apply(input, "rollback");
    }

    private void authorize(String app) {
        drafts.editor(app);
        access.require(app, AppAccess.Operation.publish);
    }

    private Map<String, Object> receipt(WorkflowRelease record, String payload) {
        if (!payload.equals(record.getPayloadHash()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency key reused");
        return Map.of(
                "appId",
                record.getAppId(),
                "publishedRevision",
                record.getReleaseVersion(),
                "requestId",
                record.getRequestHash(),
                "status",
                "published");
    }

    private Map<String, Object> apply(Command input, String operation) {
        String id = input.appId();
        if (id == null
                || input.idempotencyKey() == null
                || input.idempotencyKey().isBlank()
                || input.idempotencyKey().length() > 128
                || input.validationDigest() == null) throw invalid();
        authorize(id);
        String actor = access.current().getName();
        String key = digest(List.of(actor, id, operation, input.idempotencyKey()));
        String payload = digest(input);
        var existing = releases.findById(key);
        if (existing.isPresent()) return receipt(existing.get(), payload);
        // Resolve remote manifests outside the write transaction. No dispatch occurs here.
        var plan = prepare(input);
        if (!plan.validationDigest().equals(input.validationDigest())) throw stale();
        return transactions.execute(
                status -> {
                    if (apps.lockPublication(id) != 1) throw missing();
                    authorize(id);
                    var prior = releases.findById(key);
                    if (prior.isPresent()) return receipt(prior.get(), payload);
                    var current = drafts.load(id);
                    if (!input.expectedRevision().equals(current.revision())) throw stale();
                    if (!plan.scope().equals(access.handlerScope(id))) AppAccess.deny();
                    var snapshot = plan.draft();
                    if (input.previousPublishedRevision() != null) {
                        for (var w : snapshot.widgets().values()) checkDependency(Widget.class, w);
                        for (var theme : snapshot.themes().values())
                            checkDependency(Theme.class, theme);
                    }
                    var pending = approvals.pending(input, key, payload, actor);
                    if (pending.isPresent()) return pending.get();
                    var app = current.app();
                    int version = Objects.requireNonNullElse(app.getReleaseVersion(), 0) + 1;
                    var record =
                            new WorkflowRelease(
                                    key,
                                    payload,
                                    id,
                                    version,
                                    input.previousPublishedRevision(),
                                    actor,
                                    plan.dependencies(),
                                    encode(snapshot));
                    em.persist(record);
                    app.setReleaseVersion(version);
                    app.setIsNewVersion(input.previousPublishedRevision() != null);
                    publisher.retireMissing(snapshot);
                    publisher.writeSnapshot(
                            snapshot.app(),
                            version,
                            snapshot.pages(),
                            snapshot.routes(),
                            snapshot.panels(),
                            snapshot.instances(),
                            plan.contracts());
                    return receipt(record, payload);
                });
    }

    private <T extends BaseResource> void checkDependency(Class<T> type, T saved) {
        if (!digest(saved).equals(digest(em.find(type, saved.getId()))))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Widget or theme changed");
    }

    private String encode(Draft snapshot) {
        try {
            return JSON_FIELDS.writeValueAsString(snapshot);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

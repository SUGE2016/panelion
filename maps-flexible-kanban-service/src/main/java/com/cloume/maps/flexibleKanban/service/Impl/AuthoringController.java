package com.cloume.maps.flexibleKanban.service.Impl;

import static com.cloume.maps.flexibleKanban.service.Impl.WorkflowDrafts.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.controller.*;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequiredArgsConstructor
public class AuthoringController {
    private final WorkflowDrafts drafts;
    private final AppAccess access;
    private final AppRepository apps;
    private final WidgetRepository widgets;
    private final AppController app;
    private final PageController pages;
    private final WidgetController placement;
    private final EntityManager em;
    private final TransactionTemplate transactions;
    private final ObjectMapper mapper = new ObjectMapper();

    public enum Operation {
        create,
        page,
        place,
        configure,
        bind
    }

    public record Change(
            Operation operation,
            String appId,
            String expectedRevision,
            String idempotencyKey,
            Map<String, Object> data)
            implements DraftCommand {}

    @PostMapping("/api/v2/workflow/changes")
    public Map<String, String> apply(@RequestBody Change input) {
        if (input.operation() == null
                || input.idempotencyKey() == null
                || input.idempotencyKey().isBlank()
                || input.idempotencyKey().length() > 128
                || input.data() == null) throw invalid();
        boolean create = input.operation() == Operation.create;
        if (create) {
            if (input.appId() != null || input.expectedRevision() != null) throw invalid();
            if (access.controlled()) access.requireAdmin();
        } else if (input.appId() == null || input.expectedRevision() == null) throw invalid();
        drafts.editor(input.appId());
        if (!create) access.require(input.appId(), AppAccess.Operation.edit);
        String key =
                digest(
                        List.of(
                                access.current().getName(),
                                input.operation(),
                                Objects.toString(input.appId(), ""),
                                input.idempotencyKey()));
        String payload = digest(input);
        try {
            return transactions.execute(
                    status -> {
                        if (!create && apps.lockPublication(input.appId()) != 1) throw missing();
                        var prior = em.find(AuthoringReceipt.class, key);
                        if (prior != null) return response(prior, payload);
                        Draft draft = create ? null : drafts.load(input.appId());
                        if (!create && !draft.revision().equals(input.expectedRevision()))
                            throw stale();
                        String id = write(input, draft);
                        String appId = create ? id : input.appId();
                        em.flush();
                        em.clear();
                        Draft next = drafts.load(appId);
                        String panel = null;
                        if (input.operation() == Operation.page)
                            panel =
                                    next.panels().stream()
                                            .filter(
                                                    p ->
                                                            id.equals(p.getPageId())
                                                                    && p.getParentCode() != null
                                                                    && p.getId()
                                                                            .equals(p.getCode()))
                                            .findFirst()
                                            .orElseThrow()
                                            .getId();
                        var receipt =
                                new AuthoringReceipt(
                                        key, payload, appId, id, panel, next.revision());
                        em.persist(receipt);
                        return response(receipt, payload);
                    });
        } catch (RuntimeException failure) {
            // Concurrent first App creations have no App row to lock. The unique receipt wins;
            // the losing transaction rolls back its App before reading the committed winner.
            if (create) {
                var winner = transactions.execute(s -> em.find(AuthoringReceipt.class, key));
                if (winner != null) return response(winner, payload);
            }
            throw failure;
        }
    }

    private Map<String, String> response(AuthoringReceipt row, String hash) {
        if (!hash.equals(row.getPayloadHash())) throw stale();
        drafts.editor(row.getAppId());
        Map<String, String> out = new LinkedHashMap<>();
        out.put("appId", row.getAppId());
        out.put("requestId", row.getRequestHash());
        out.put("resourceId", row.getResourceId());
        out.put("revision", row.getRevision());
        if (row.getPanelId() != null) out.put("panelId", row.getPanelId());
        return out;
    }

    private <T> T fields(Change input, Class<T> type, String... allowed) {
        if (!Set.of(allowed).containsAll(input.data().keySet())) throw invalid();
        try {
            return mapper.convertValue(input.data(), type);
        } catch (IllegalArgumentException malformed) {
            throw invalid();
        }
    }

    private String write(Change input, Draft draft) {
        RestResponse<?> result;
        switch (input.operation()) {
            case create ->
                    result =
                            app.createApp(
                                    fields(
                                            input, App.class, "name", "comment", "appType",
                                            "stats"));
            case page -> {
                var page =
                        fields(
                                input,
                                MapsPage.class,
                                "name",
                                "title",
                                "path",
                                "styles",
                                "options",
                                "navcomponent",
                                "disabled");
                if (page.getName() == null || page.getName().isBlank()) throw invalid();
                page.setAppId(input.appId());
                if (page.getDisabled() == null) page.setDisabled(false);
                result = pages.createPage(page);
            }
            case place, configure -> {
                var row =
                        fields(
                                input,
                                PanelWidgetRelation.class,
                                "panelId",
                                "widgetId",
                                "widgetName",
                                "index",
                                "data");
                if (row.getWidgetId() == null || row.getIndex() == null || row.getIndex() < 0)
                    throw invalid();
                var panel =
                        draft.panels().stream()
                                .filter(p -> active(p) && p.getId().equals(row.getPanelId()))
                                .findFirst()
                                .orElseThrow(WorkflowDrafts::missing);
                draft.page(panel.getPageId());
                if (row.getData() == null) row.setData(new JSONObject());
                if (input.operation() == Operation.place) {
                    widgets.findById(row.getWidgetId())
                            .filter(WorkflowDrafts::active)
                            .orElseThrow(WorkflowDrafts::missing);
                    row.setDataString(row.getData().toJSONString());
                    result = placement.createRelation(row);
                } else {
                    if (draft.rows(panel.getPageId()).stream()
                            .noneMatch(i -> i.getId().equals(row.getWidgetId()))) throw missing();
                    result = placement.modifyRelation(row);
                }
            }
            case bind -> {
                var route =
                        fields(
                                input,
                                PageRoute.class,
                                "id",
                                "eventName",
                                "handler",
                                "enabled",
                                "pageId",
                                "widgetId",
                                "data");
                if (!(input.data().get("pageId") instanceof String page)
                        || !(input.data().get("widgetId") instanceof String instance))
                    throw invalid();
                if (page == null || route.getData() == null || route.getHandler() == null)
                    throw invalid();
                draft.page(page);
                if (route.getId() != null
                        && draft.routes().stream()
                                .noneMatch(
                                        r ->
                                                active(r)
                                                        && r.getId().equals(route.getId())
                                                        && page.equals(r.getPageId())))
                    throw missing();
                route.setTarget(new JSONObject());
                route.getTarget().put("appId", input.appId());
                route.getTarget().put("pageId", page);
                route.getTarget().put("widgetId", instance);
                route.setWidgetId(instance);
                // Jackson leaves nested input and output maps as LinkedHashMap. Validate the same
                // JSON representation used for the persisted draft and release.
                route.setData(JSON.parseObject(route.getData().toJSONString()));
                draft.ports(page, access.handlerScope(input.appId()))
                        .checkTargets(route, route.getData());
                result = app.createdPageRoute(route);
            }
            default -> throw invalid();
        }
        if (result.getCode() != 0 || !(result.getResult() instanceof BaseResource saved))
            throw invalid();
        return saved.getId();
    }
}

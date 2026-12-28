package com.cloume.maps.flexibleKanban.service.Impl;

import static com.cloume.maps.flexibleKanban.service.Impl.WorkflowDrafts.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.AppRepository;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.workflow.routing.WorkflowSchema;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/v2/workflow")
@RequiredArgsConstructor
public class DraftWorkflowController {
    private final WorkflowDrafts drafts;
    private final AppRepository apps;
    private final AppAccess access;
    private final HandlerRegistry handlers;
    private final PreviewRunner runner;

    @GetMapping("/drafts")
    public Map<String, Object> list(
            @RequestParam(name = "app-id", required = false) String appId,
            @RequestParam(name = "page-id", required = false) String pageId,
            @RequestParam(required = false) String revision,
            @RequestParam(defaultValue = "0") int cursor,
            @RequestParam(defaultValue = "50") int limit) {
        if (cursor < 0 || cursor > 100000 || limit < 1 || limit > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (appId == null) {
            drafts.editor(null);
            if (pageId != null || revision != null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            var read = access.allowedApps(AppAccess.Operation.read);
            var edit = access.allowedApps(AppAccess.Operation.edit);
            var page =
                    apps.findAll(
                            (a, q, b) ->
                                    b.and(
                                            b.isFalse(a.get("isRemoved")),
                                            read == null ? b.conjunction() : a.get("id").in(read),
                                            edit == null ? b.conjunction() : a.get("id").in(edit)),
                            PageRequest.of(cursor, limit, Sort.by("id")));
            return Map.of(
                    "kind",
                    "apps",
                    "items",
                    page.stream()
                            .map(
                                    a ->
                                            Map.of(
                                                    "id",
                                                    a.getId(),
                                                    "name",
                                                    Objects.toString(a.getName(), a.getId())))
                            .toList(),
                    "nextCursor",
                    page.hasNext() ? String.valueOf(cursor + 1) : "");
        }
        Draft draft = drafts.load(appId);
        var current = draft.revision();
        if (revision != null && !revision.equals(current)) throw stale();
        var hidden = access.hiddenPages(appId);
        List<?> items;
        if (pageId == null) {
            items =
                    draft.pages().stream()
                            .filter(WorkflowDrafts::active)
                            .filter(p -> !hidden.contains(p.getId()))
                            .map(
                                    p ->
                                            Map.of(
                                                    "id",
                                                    p.getId(),
                                                    "name",
                                                    Objects.toString(p.getName(), p.getId()),
                                                    "appId",
                                                    appId))
                            .toList();
        } else {
            if (hidden.contains(pageId)) throw missing();
            draft.page(pageId);
            var catalog = handlers.catalog();
            var allowed = catalog.allowedRefs(access.handlerScope(appId));
            items =
                    draft.rows(pageId).stream()
                            .skip((long) cursor * limit)
                            .limit(limit + 1)
                            .map(row -> describe(draft, row, pageId, allowed))
                            .toList();
        }
        int start = pageId == null ? Math.min(items.size(), cursor * limit) : 0;
        int end = Math.min(items.size(), start + limit);
        return Map.of(
                "kind",
                pageId == null ? "pages" : "widgets",
                "revision",
                current,
                "publishedRevision",
                Objects.toString(draft.app().getReleaseVersion(), "0"),
                "items",
                items.subList(start, end),
                "nextCursor",
                end < items.size() ? String.valueOf(cursor + 1) : "");
    }

    private Map<String, Object> describe(
            Draft draft, PanelWidgetRelation row, String page, Set<String> allowed) {
        var widget = draft.widgets().get(row.getWidgetId());
        JSONObject meta = active(widget) ? JSON.parseObject(widget.getEventsString()) : null;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appId", draft.app().getId());
        result.put("pageId", page);
        result.put("id", row.getId());
        result.put("name", Objects.toString(row.getWidgetName(), row.getId()));
        for (String direction : List.of("emits", "listens")) {
            List<Object> ports = new ArrayList<>();
            result.put(direction, ports);
            if (meta == null || !(meta.get(direction) instanceof List<?> entries)) continue;
            for (Object entry : entries) {
                String name =
                        entry instanceof JSONObject port
                                ? port.getString("name")
                                : entry instanceof String s ? s : null;
                if (name == null
                        || name.isBlank()
                        || name.startsWith("hook:")
                        || name.startsWith("update:")) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", name);
                if (entry instanceof JSONObject port
                        && port.get("schema") instanceof JSONObject schema)
                    item.put("schema", schema);
                if (direction.equals("emits")) {
                    var matches =
                            draft.routes().stream()
                                    .filter(
                                            r ->
                                                    active(r)
                                                            && !Boolean.FALSE.equals(r.getEnabled())
                                                            && page.equals(r.getPageId())
                                                            && row.getId().equals(r.getWidgetId())
                                                            && name.equals(r.getEventName()))
                                    .toList();
                    item.put("bound", !matches.isEmpty());
                    item.put(
                            "bindings",
                            matches.stream()
                                    .filter(r -> allowed.contains(r.getHandler()))
                                    .map(PageRoute::getId)
                                    .toList());
                }
                ports.add(item);
            }
        }
        return result;
    }

    public record Preview(
            String appId,
            String pageId,
            String bindingId,
            String expectedRevision,
            Map<String, Object> data)
            implements DraftCommand {}

    @PostMapping("/previews")
    public Map<String, Object> preview(@RequestBody Preview input) {
        if (input.appId() == null || input.pageId() == null || input.data() == null)
            throw invalid();
        Draft draft = drafts.load(input.appId());
        if (!draft.revision().equals(input.expectedRevision())) throw stale();
        if (access.hiddenPages(input.appId()).contains(input.pageId())) throw missing();
        var page = draft.page(input.pageId());
        if (Boolean.TRUE.equals(page.getDisabled())) throw missing();
        var route =
                draft.routes().stream()
                        .filter(
                                r ->
                                        active(r)
                                                && !Boolean.FALSE.equals(r.getEnabled())
                                                && page.getId().equals(r.getPageId())
                                                && r.getId().equals(input.bindingId()))
                        .findFirst()
                        .orElseThrow(WorkflowDrafts::missing);
        var scope = access.handlerScope(input.appId());
        var handler = handlers.catalog().require(scope, route.getHandler());
        var ports = draft.ports(input.pageId(), scope);
        var config = contract(ports, route, handler);
        ports.checkTargets(route, config);
        if (!WorkflowSchema.accepts(config.get("inputSchema"), input.data())) throw invalid();
        var output =
                runner.run(handler.getId(), config.getString("workflowRevision"), input.data());
        var targets = config.getJSONObject("outputs");
        var schemas = config.getJSONObject("outputSchemas");
        if (targets == null || output.isEmpty()) throw invalid();
        for (var key : output.keySet())
            if (!targets.containsKey(key)
                    || !WorkflowSchema.accepts(
                            schemas == null ? null : schemas.get(key), output.get(key)))
                throw invalid();
        if (!drafts.load(input.appId()).revision().equals(input.expectedRevision())) throw stale();
        var current =
                handlers.catalog().require(access.handlerScope(input.appId()), route.getHandler());
        if (!current.getId().equals(handler.getId()) || !current.matchesSnapshot(config))
            throw stale();
        return Map.of(
                "status",
                "completed",
                "revision",
                input.expectedRevision(),
                "bindingId",
                route.getId(),
                "outputs",
                output,
                "targets",
                targets);
    }
}

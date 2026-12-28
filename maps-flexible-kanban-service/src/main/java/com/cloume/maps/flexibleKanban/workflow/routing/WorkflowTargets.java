package com.cloume.maps.flexibleKanban.workflow.routing;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.client.*;
import com.cloume.maps.flexibleKanban.security.EditorDelegation;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;

import jakarta.persistence.criteria.Predicate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/** Published binding discovery under the current editor's own App grants. */
@Service
public class WorkflowTargets {
    private final AppAccess access;
    private final HandlerRegistry handlers;
    private final AppClientRepository apps;
    private final PageClientRepository pages;
    private final PageRouteClientRepository bindings;
    private final PanelForPageClientRepository panels;
    private final PanelWidgetRelationClientRepository widgets;
    private final String engineUser;

    public WorkflowTargets(
            AppAccess access,
            HandlerRegistry handlers,
            AppClientRepository apps,
            PageClientRepository pages,
            PageRouteClientRepository bindings,
            PanelForPageClientRepository panels,
            PanelWidgetRelationClientRepository widgets,
            @Value("${kanban.workflow.routing.engine-user:nodered}") String engineUser) {
        this.access = access;
        this.handlers = handlers;
        this.apps = apps;
        this.pages = pages;
        this.bindings = bindings;
        this.panels = panels;
        this.widgets = widgets;
        this.engineUser = engineUser;
    }

    public Map<String, Object> list(
            String appId, String pageId, String revision, int cursor, int limit) {
        String subject = access.current().getName();
        if (engineUser.equals(subject) || handlers.isExecutionUser(subject)) AppAccess.deny();
        if (cursor < 0 || cursor > 100000 || limit < 1 || limit > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid pagination");
        var delegated =
                access.current().getAuthorities().stream()
                        .map(a -> a.getAuthority())
                        .filter(a -> a.startsWith(EditorDelegation.AUTHORITY))
                        .map(a -> a.substring(EditorDelegation.AUTHORITY.length()))
                        .toList();
        var pageable = PageRequest.of(cursor, limit, Sort.by("id"));
        if (appId == null) {
            if (pageId != null || revision != null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            List<String> readable = access.allowedApps(AppAccess.Operation.read);
            List<String> editable = access.allowedApps(AppAccess.Operation.edit);
            if (readable != null) readable.addAll(delegated);
            if (editable != null) editable.addAll(delegated);
            var result =
                    apps.findAll(
                            (root, q, cb) -> {
                                List<Predicate> filters = new ArrayList<>();
                                filters.add(cb.isFalse(root.get("isRemoved")));
                                filters.add(cb.isTrue(root.get("isRelease")));
                                filters.add(cb.isNotNull(root.get("releaseVersion")));
                                if (readable != null) filters.add(root.get("id").in(readable));
                                if (editable != null) filters.add(root.get("id").in(editable));
                                return cb.and(filters.toArray(Predicate[]::new));
                            },
                            pageable);
            return result(
                    "apps",
                    result.getContent().stream()
                            .map(
                                    a ->
                                            Map.of(
                                                    "id",
                                                    a.getId(),
                                                    "name",
                                                    Objects.toString(a.getName(), a.getId()),
                                                    "revision",
                                                    a.getReleaseVersion().toString()))
                            .toList(),
                    result.hasNext(),
                    cursor);
        }
        // Hide both absent and unauthorized references; names must not leak through discovery.
        if (!delegated.contains(appId)
                && (!access.allowsCurrent(appId, AppAccess.Operation.read)
                        || !access.allowsCurrent(appId, AppAccess.Operation.edit))) missing();
        AppClient app = apps.findById(appId).orElseThrow(WorkflowTargets::notFound);
        if (Boolean.TRUE.equals(app.getIsRemoved())
                || !Boolean.TRUE.equals(app.getIsRelease())
                || app.getReleaseVersion() == null) missing();
        String version = app.getReleaseVersion().toString();
        if (revision != null && !version.equals(revision))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Published version changed");
        var hidden = access.hiddenPages(appId);
        if (pageId == null) {
            var result =
                    pages.findAll(
                            (root, q, cb) ->
                                    cb.and(
                                            cb.equal(root.get("appId"), appId),
                                            hidden.isEmpty()
                                                    ? cb.conjunction()
                                                    : root.get("id").in(hidden).not(),
                                            cb.isFalse(root.get("isRemoved")),
                                            cb.or(
                                                    cb.isFalse(root.get("disabled")),
                                                    cb.isNull(root.get("disabled")))),
                            pageable);
            return result(
                    "pages",
                    result.getContent().stream()
                            .map(
                                    p ->
                                            Map.of(
                                                    "id",
                                                    p.getId(),
                                                    "appId",
                                                    appId,
                                                    "name",
                                                    Objects.toString(p.getName(), p.getId()),
                                                    "revision",
                                                    version))
                            .toList(),
                    result.hasNext(),
                    cursor);
        }
        if (hidden.contains(pageId)) missing();
        MapsPageClient page = pages.findById(pageId).orElseThrow(WorkflowTargets::notFound);
        if (!appId.equals(page.getAppId())
                || Boolean.TRUE.equals(page.getIsRemoved())
                || Boolean.TRUE.equals(page.getDisabled())) missing();
        Map<String, String> names = new HashMap<>();
        for (var panel : panels.findAllByPageIdAndIsRemovedFalse(pageId))
            for (var widget : widgets.findAllByPanelId(panel.getId())) {
                if (!Boolean.TRUE.equals(widget.getIsRemoved()))
                    names.put(
                            widget.getId(),
                            Objects.toString(widget.getWidgetName(), widget.getId()));
            }
        var scope = access.handlerScope(appId);
        if (!scope.shared() && scope.ids().isEmpty())
            return result("bindings", List.of(), false, cursor);
        var catalog = handlers.catalog();
        var allowed = catalog.allowedRefs(scope);
        var result =
                bindings.findAll(
                        (root, q, cb) ->
                                cb.and(
                                        cb.equal(root.get("appId"), appId),
                                        hidden.isEmpty()
                                                ? cb.conjunction()
                                                : root.get("id").in(hidden).not(),
                                        cb.equal(root.get("fromPageId"), pageId),
                                        root.get("handler").in(allowed),
                                        cb.isFalse(root.get("isRemoved")),
                                        cb.isTrue(root.get("enabled"))),
                        pageable);
        List<Map<String, Object>> items = new ArrayList<>();
        for (var binding : result.getContent()) {
            if (!allowed.contains(binding.getHandler())) continue;
            if (!names.containsKey(binding.getWidgetId()) || binding.getHandler() == null) continue;
            JSONObject data;
            try {
                data = JSON.parseObject(binding.getDataString());
            } catch (RuntimeException invalid) {
                continue;
            }
            if (data == null
                    || !(data.get("outputs") instanceof JSONObject outputs)
                    || outputs.isEmpty()) continue;
            List<Map<String, String>> outputRows = new ArrayList<>();
            boolean valid = true;
            for (String output : outputs.keySet()) {
                String target = outputs.getString(output);
                if (!names.containsKey(target)) {
                    valid = false;
                    break;
                }
                outputRows.add(
                        Map.of(
                                "name",
                                output,
                                "widgetId",
                                target,
                                "widgetName",
                                names.get(target),
                                "appId",
                                appId,
                                "pageId",
                                pageId));
            }
            if (!valid) continue;
            outputRows.sort(Comparator.comparing(row -> row.get("name")));
            var inputs = data.getJSONObject("inputs");
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", binding.getId());
            item.put("appId", appId);
            item.put("pageId", pageId);
            item.put("revision", version);
            item.put("widgetId", binding.getWidgetId());
            item.put("widgetName", names.get(binding.getWidgetId()));
            item.put("eventName", Objects.toString(binding.getEventName(), ""));
            var handler = catalog.resolve(binding.getHandler());
            item.put("handler", handler.executionTarget());
            item.put("handlerId", handler.getId());
            item.put(
                    "inputs",
                    inputs == null ? List.of() : inputs.keySet().stream().sorted().toList());
            item.put("outputs", outputRows);
            item.put("inputSchema", data.get("inputSchema"));
            item.put("outputSchemas", data.get("outputSchemas"));
            item.put("workflowRevision", data.get("workflowRevision"));
            items.add(item);
        }
        return result("bindings", items, result.hasNext(), cursor);
    }

    private static Map<String, Object> result(String kind, Object items, boolean more, int cursor) {
        return Map.of(
                "kind",
                kind,
                "items",
                items,
                "nextCursor",
                more ? Integer.toString(cursor + 1) : "");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Target unavailable");
    }

    private static void missing() {
        throw notFound();
    }
}

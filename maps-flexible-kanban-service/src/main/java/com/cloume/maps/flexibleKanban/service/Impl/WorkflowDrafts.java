package com.cloume.maps.flexibleKanban.service.Impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.workflow.routing.WorkflowSchema;
import com.fasterxml.jackson.annotation.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.introspect.*;
import com.fasterxml.jackson.databind.json.JsonMapper;

import jakarta.persistence.Transient;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
@RequiredArgsConstructor
class WorkflowDrafts {
    private final AppAccess access;
    private final HandlerRegistry handlers;
    private final AppRepository apps;
    private final PageRepository pages;
    private final PanelForPageRepository panels;
    private final PanelWidgetRelationRepository instances;
    private final PageRouteRepository routes;
    private final WidgetRepository widgets;
    private final ThemeRepository themes;

    @Value("${kanban.workflow.routing.engine-user:nodered}")
    private String engineUser;

    // The API view hides stored JSON columns. Fingerprint persisted fields, never computed getters.
    static final ObjectMapper JSON_FIELDS =
            JsonMapper.builder()
                    .visibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.NONE)
                    .visibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY)
                    .annotationIntrospector(
                            new JacksonAnnotationIntrospector() {
                                @Override
                                public boolean hasIgnoreMarker(AnnotatedMember m) {
                                    return m.hasAnnotation(Transient.class);
                                }
                            })
                    .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                    .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    .build();

    static String digest(Object value) {
        try {
            return "sha256:"
                    + HexFormat.of()
                            .formatHex(
                                    java.security.MessageDigest.getInstance("SHA-256")
                                            .digest(JSON_FIELDS.writeValueAsBytes(value)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    record Draft(
            App app,
            List<MapsPage> pages,
            List<PanelForPage> panels,
            List<PanelWidgetRelation> instances,
            List<PageRoute> routes,
            Map<String, Widget> widgets,
            Map<String, Theme> themes) {
        String revision() {
            return digest(this);
        }

        List<PanelWidgetRelation> rows(String page) {
            Set<String> ids = new HashSet<>();
            for (var p : panels) if (active(p) && page.equals(p.getPageId())) ids.add(p.getId());
            return instances.stream()
                    .filter(i -> active(i) && ids.contains(i.getPanelId()))
                    .toList();
        }

        MapsPage page(String id) {
            return pages.stream()
                    .filter(p -> active(p) && id.equals(p.getId()))
                    .findFirst()
                    .orElseThrow(WorkflowDrafts::missing);
        }

        LocalInputs ports(String page, AppAccess.HandlerScope scope) {
            var inputs = new LocalInputs(widgets::get);
            try {
                inputs.validate(rows(page), scope);
            } catch (IllegalArgumentException e) {
                throw invalid();
            }
            return inputs;
        }
    }

    interface DraftCommand {
        @com.fasterxml.jackson.annotation.JsonAnySetter
        default void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("Unknown command field");
        }
    }

    static boolean active(BaseResource item) {
        return item != null && !Boolean.TRUE.equals(item.getIsRemoved());
    }

    static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Target unavailable");
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY, "Invalid draft binding");
    }

    static ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Revision changed");
    }

    void editor(String app) {
        String user = access.current().getName();
        if (engineUser.equals(user) || handlers.isExecutionUser(user)) AppAccess.deny();
        if (app != null
                && (!access.allowsCurrent(app, AppAccess.Operation.read)
                        || !access.allowsCurrent(app, AppAccess.Operation.edit))) throw missing();
    }

    private void theme(String data, Map<String, Theme> result) {
        JSONObject options = JSON.parseObject(data);
        String id = options == null ? null : options.getString("themeId");
        if (id != null && !id.isBlank())
            result.computeIfAbsent(id, k -> themes.findById(k).orElse(null));
    }

    Draft load(String id) {
        editor(id);
        var app =
                apps.findById(id)
                        .filter(WorkflowDrafts::active)
                        .orElseThrow(WorkflowDrafts::missing);
        var ps = pages.findAllByAppId(id);
        List<PanelForPage> layouts = new ArrayList<>();
        List<PageRoute> bindings = new ArrayList<>();
        List<PanelWidgetRelation> rows = new ArrayList<>();
        Map<String, Widget> catalog = new TreeMap<>();
        Map<String, Theme> styles = new TreeMap<>();
        theme(app.getStatsString(), styles);
        for (var page : ps) {
            theme(page.getOptionsString(), styles);
            bindings.addAll(routes.findAllByAppIdAndPageId(id, page.getId()));
            layouts.addAll(panels.findAllByPageId(page.getId()));
        }
        for (var panel : layouts) rows.addAll(instances.findAllByPanelId(panel.getId()));
        for (var item : rows)
            if (item.getWidgetId() != null)
                catalog.computeIfAbsent(
                        item.getWidgetId(), key -> widgets.findById(key).orElse(null));
        for (var list : List.of(ps, layouts, rows, bindings))
            list.sort(Comparator.comparing(BaseResource::getId));
        return new Draft(app, ps, layouts, rows, bindings, catalog, styles);
    }

    static JSONObject contract(
            LocalInputs ports,
            PageRoute route,
            com.cloume.maps.flexibleKanban.handler.HandlerDescriptor handler) {
        var config = JSON.parseObject(route.getDataString());
        if (handler.hasContract()) config = JSON.parseObject(ports.snapshot(handler, config));
        WorkflowSchema.contract(config);
        return config == null ? new JSONObject() : config;
    }
}

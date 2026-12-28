package com.cloume.maps.flexibleKanban.security.access;

import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.response.RestResponse;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
public class AppAccessController {
    private final AppAccess access;
    @jakarta.annotation.Resource private AppResources resources;
    private final com.cloume.maps.flexibleKanban.dao.AppRepository apps;
    private final String editorUrl;
    private final HandlerRegistry handlers;

    public AppAccessController(
            AppAccess access,
            com.cloume.maps.flexibleKanban.dao.AppRepository apps,
            HandlerRegistry handlers,
            @org.springframework.beans.factory.annotation.Value("${kanban.workflow.editor-url:}")
                    String editorUrl) {
        this.access = access;
        this.apps = apps;
        this.editorUrl = editorUrl;
        this.handlers = handlers;
    }

    private void requireEditor(String appId) {
        access.current();
        access.require(appId, AppAccess.Operation.read);
        access.require(appId, AppAccess.Operation.edit);
        var app =
                apps.findById(appId)
                        .orElseThrow(
                                () ->
                                        new org.springframework.web.server.ResponseStatusException(
                                                org.springframework.http.HttpStatus.NOT_FOUND));
        if (Boolean.TRUE.equals(app.getIsRemoved()))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND);
    }

    @GetMapping("/api/v1/access/apps/{appId}/handlers")
    public RestResponse<?> handlers(@PathVariable String appId) {
        requireEditor(appId);
        return RestResponse.good(handlers.listForApp(appId));
    }

    @GetMapping("/api/v1/access/apps/{appId}/handler-grants")
    public Set<String> handlerGrants(@PathVariable String appId) {
        return access.handlerGrants(appId);
    }

    @PutMapping("/api/v1/access/apps/{appId}/handler-grants")
    public Map<String, Boolean> replaceHandlerGrants(
            @PathVariable String appId, @RequestBody Set<String> ids) {
        access.replaceHandlerGrants(appId, ids);
        return Map.of("updated", true);
    }

    @GetMapping("/api/access/apps/{appId}/editor")
    public Map<String, Object> editor(@PathVariable String appId) {
        requireEditor(appId);
        if (editorUrl.isBlank()) return Map.of("enabled", false);
        try {
            var uri = java.net.URI.create(editorUrl);
            boolean local =
                    Set.of("localhost", "127.0.0.1", "[::1]")
                            .contains(Objects.toString(uri.getHost(), ""));
            if (!("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()))
                    || uri.getHost() == null
                    || uri.getUserInfo() != null
                    || uri.getRawQuery() != null
                    || uri.getFragment() != null) throw new IllegalArgumentException();
            return Map.of("enabled", true, "url", uri.toString(), "appId", appId);
        } catch (IllegalArgumentException invalid) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Invalid editor URL");
        }
    }

    @GetMapping("/api/v2/access/apps/{appId}/pages/{pageId}/limits")
    public List<Map<String, Object>> limits(
            @PathVariable String appId, @PathVariable String pageId) {
        AppResources.same(appId, resources.page(pageId));
        return access.limits(appId, pageId);
    }

    @PutMapping("/api/v2/access/apps/{appId}/pages/{pageId}/limits/{subject}")
    public Map<String, Boolean> limit(
            @PathVariable String appId,
            @PathVariable String pageId,
            @PathVariable String subject,
            @RequestBody Set<AppAccess.Operation> permissions) {
        AppResources.same(appId, resources.page(pageId));
        access.limit(appId, pageId, subject, permissions);
        return Map.of("updated", true);
    }

    @DeleteMapping("/api/v2/access/apps/{appId}/pages/{pageId}/limits/{subject}")
    public Map<String, Boolean> inherit(
            @PathVariable String appId, @PathVariable String pageId, @PathVariable String subject) {
        AppResources.same(appId, resources.page(pageId));
        access.limit(appId, pageId, subject, null);
        return Map.of("updated", true);
    }

    @GetMapping("/api/access/mode")
    public Map<String, String> mode() {
        return Map.of("mode", access.controlled() ? "controlled" : "shared");
    }

    @GetMapping("/api/access/apps/{appId}/grants")
    public List<Map<String, Object>> grants(@PathVariable String appId) {
        return access.grants(appId);
    }

    @PutMapping("/api/access/apps/{appId}/grants/{subject}")
    public Map<String, Boolean> replace(
            @PathVariable String appId,
            @PathVariable String subject,
            @RequestBody Set<AppAccess.Operation> operations) {
        access.replace(appId, subject, operations);
        return Map.of("updated", true);
    }
}

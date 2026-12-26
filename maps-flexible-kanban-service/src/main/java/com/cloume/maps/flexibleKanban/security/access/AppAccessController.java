package com.cloume.maps.flexibleKanban.security.access;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/access")
public class AppAccessController {
    private final AppAccess access;
    private final com.cloume.maps.flexibleKanban.dao.AppRepository apps;
    private final String editorUrl;

    public AppAccessController(
            AppAccess access,
            com.cloume.maps.flexibleKanban.dao.AppRepository apps,
            @org.springframework.beans.factory.annotation.Value("${kanban.workflow.editor-url:}")
                    String editorUrl) {
        this.access = access;
        this.apps = apps;
        this.editorUrl = editorUrl;
    }

    @GetMapping("/apps/{appId}/editor")
    public Map<String, Object> editor(@PathVariable String appId) {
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

    @GetMapping("/mode")
    public Map<String, String> mode() {
        return Map.of("mode", access.controlled() ? "controlled" : "shared");
    }

    @GetMapping("/apps/{appId}/grants")
    public List<Map<String, Object>> grants(@PathVariable String appId) {
        return access.grants(appId);
    }

    @PutMapping("/apps/{appId}/grants/{subject}")
    public Map<String, Boolean> replace(
            @PathVariable String appId,
            @PathVariable String subject,
            @RequestBody Set<AppAccess.Operation> operations) {
        access.replace(appId, subject, operations);
        return Map.of("updated", true);
    }
}

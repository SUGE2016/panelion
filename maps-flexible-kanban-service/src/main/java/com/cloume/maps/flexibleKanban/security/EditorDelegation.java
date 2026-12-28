package com.cloume.maps.flexibleKanban.security;

import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jwt.JWTClaimsSet;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
@RequiredArgsConstructor
public class EditorDelegation {
    public static final String PURPOSE = "workflow.targets";
    public static final String AUTHORITY = "TARGET:";
    private static final long TTL = 600_000;
    private final JwtUtil jwt;
    private final HandlerRegistry handlers;

    @Value("${kanban.workflow.routing.engine-user:nodered}")
    private String engineUser;

    private Map<String, List<String>> mapping = Map.of();

    @Value("${kanban.editor.groups:}")
    void configure(String value) throws java.io.IOException {
        if (!value.isBlank())
            mapping =
                    new ObjectMapper()
                            .readValue(value, new TypeReference<Map<String, List<String>>>() {});
    }

    /** Only the server-side OIDC UserInfo response can supply group membership. */
    public Set<String> allowedApps(Map<?, ?> userInfo) {
        Set<String> ids = new TreeSet<>();
        if (mapping.isEmpty()
                || userInfo == null
                || !(userInfo.get("sub") instanceof String sub)
                || sub.isBlank()
                || !(userInfo.get("groups") instanceof List<?> groups)) return ids;
        for (Object item : groups)
            if (item instanceof String name) ids.addAll(mapping.getOrDefault(name, List.of()));
        if (ids.size() > 64 || ids.stream().anyMatch(id -> !id.matches("[a-zA-Z0-9_-]{1,64}")))
            AppAccess.deny();
        return ids;
    }

    public Map<String, Object> issue(String username, String parent) {
        if (engineUser.equals(username) || handlers.isExecutionUser(username)) AppAccess.deny();
        Date now = new Date();
        long expires = now.getTime() + TTL;
        JWTClaimsSet.Builder builder =
                new JWTClaimsSet.Builder()
                        .subject(username)
                        .jwtID(UUID.randomUUID().toString())
                        .issueTime(now)
                        .claim("purpose", PURPOSE);
        if (parent != null) {
            String raw = AuthTokenService.stripBearer(parent);
            var session = jwt.parseSigned(raw);
            if (session.getClaim("purpose") != null || !username.equals(session.getSubject()))
                AppAccess.deny();
            expires = Math.min(expires, session.getExpirationTime().getTime());
            builder.claim("parent", jwt.revokeKey(raw));
            if (session.getClaim("editorApps") != null) {
                expires = Math.min(expires, session.getIssueTime().getTime() + TTL);
                if (expires <= now.getTime())
                    throw new ResponseStatusException(
                            HttpStatus.UNAUTHORIZED, "Refresh SSO membership");
                builder.claim("editorApps", session.getClaim("editorApps"));
            }
        }
        String token = jwt.sign(builder.expirationTime(new Date(expires)).build());
        return Map.of(
                "purpose", PURPOSE, "token", token, "username", username, "expiresAt", expires);
    }
}

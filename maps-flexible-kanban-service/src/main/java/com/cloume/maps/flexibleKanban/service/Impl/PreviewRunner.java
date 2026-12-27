package com.cloume.maps.flexibleKanban.service.Impl;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.net.*;
import java.util.Map;

/**
 * Separate, administrator-provisioned test deployment. No production dispatch or callback ticket.
 */
@Component
class PreviewRunner {
    private static final int LIMIT = 65536;
    private final ObjectMapper json = new ObjectMapper();

    @Value("${kanban.preview.url:}")
    private String url;

    @Value("${kanban.preview.handler:}")
    private String handler;

    @Value("${kanban.preview.token:}")
    private String token;

    Map<?, ?> run(String id, String revision, Map<String, Object> data) {
        if (url.isBlank() || token.isBlank() || !id.equals(handler) || revision == null)
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "PREVIEW_UNSUPPORTED");
        HttpURLConnection http = null;
        try {
            byte[] body =
                    json.writeValueAsBytes(
                            Map.of("handlerId", id, "revision", revision, "data", data));
            if (body.length > LIMIT) throw WorkflowDrafts.invalid();
            http = (HttpURLConnection) URI.create(url).toURL().openConnection(Proxy.NO_PROXY);
            http.setConnectTimeout(3000);
            http.setReadTimeout(5000);
            http.setInstanceFollowRedirects(false);
            http.setDoOutput(true);
            http.setRequestMethod("POST");
            http.setFixedLengthStreamingMode(body.length);
            http.setRequestProperty("Authorization", "Bearer " + token);
            http.setRequestProperty("Content-Type", "application/json");
            try (var out = http.getOutputStream()) {
                out.write(body);
            }
            if (http.getResponseCode() == 409) throw WorkflowDrafts.stale();
            if (http.getResponseCode() != 200) throw unavailable();
            try (var in = http.getInputStream()) {
                byte[] raw = in.readNBytes(LIMIT + 1);
                if (raw.length > LIMIT) throw unavailable();
                var result = json.readValue(raw, Map.class);
                if (!id.equals(result.get("handlerId")) || !revision.equals(result.get("revision")))
                    throw WorkflowDrafts.stale();
                if (!(result.get("outputs") instanceof Map<?, ?> values)) throw unavailable();
                return values;
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw unavailable();
        } finally {
            if (http != null) http.disconnect();
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Preview unavailable");
    }
}

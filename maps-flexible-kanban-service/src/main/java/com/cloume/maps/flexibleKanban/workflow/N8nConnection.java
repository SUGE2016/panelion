package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.handler.HandlerDescriptor;
import com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One synchronous production webhook per handler. Routing stays inside Panelion. */
final class N8nConnection implements WorkflowEngine {
    private final WorkflowEngines.Connection connection;
    private final List<HandlerDescriptor> handlers;
    private final RestTemplate http;

    N8nConnection(WorkflowEngines.Connection connection) {
        this.connection = connection;
        URI base = URI.create(connection.startUrl());
        if (base.getHost() == null
                || !("https".equals(base.getScheme())
                        || ("http".equals(base.getScheme())
                                && Set.of("127.0.0.1", "localhost", "[::1]")
                                        .contains(base.getHost())))
                || base.getUserInfo() != null
                || base.getRawQuery() != null
                || base.getFragment() != null
                || !base.getPath().endsWith("/webhook/")
                || connection.token() == null
                || !connection.token().matches("[A-Za-z0-9._~-]{16,512}")
                || connection.engineUser() != null)
            throw new IllegalArgumentException("Invalid n8n webhook connection");
        handlers = WorkflowEngines.mappedHandlers(connection);
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(10000);
        http = new RestTemplate(factory);
        http.setErrorHandler(new org.springframework.web.client.NoOpResponseErrorHandler());
    }

    public String connectionId() {
        return connection.id();
    }

    public List<HandlerDescriptor> handlers() {
        return handlers;
    }

    public Set<Capability> capabilities() {
        return Set.of(Capability.START, Capability.REVISION_GUARD);
    }

    public Prepared prepare(HandlerDescriptor handler, JSONObject config) {
        String target = handler.executionTarget();
        if (!connection.handlers().containsValue(target)
                || config == null
                || config.getJSONObject("outputs") == null
                || config.getJSONObject("outputs").size() != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "n8n requires one output");
        String output = config.getJSONObject("outputs").keySet().iterator().next();
        URI endpoint = endpoint(target, config.getString("workflowRevision"));
        Control control =
                new Control() {
                    @Override
                    public String destination() {
                        return endpoint.toASCIIString();
                    }
                };
        return new Prepared(
                "n8n:" + connectionId(),
                (context, input, ticket, reply) -> {
                    var body =
                            Map.of(
                                    "executionId",
                                    context.executionId(),
                                    "requestId",
                                    context.requestId(),
                                    "input",
                                    input);
                    String result = post(endpoint, body);
                    reply.accept(
                            new ReplyRouter.Result(
                                    context.executionId(),
                                    1,
                                    ReplyRouter.Kind.COMPLETED,
                                    output,
                                    result));
                },
                control);
    }

    private URI endpoint(String target, String revision) {
        URI base = URI.create(connection.startUrl());
        if (revision == null) return base.resolve(target);
        if (!revision.matches("sha256:[0-9a-f]{64}"))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid n8n revision");
        JSONObject manifest;
        try {
            manifest = JSON.parseObject(post(base.resolve(target + "/manifest"), Map.of()));
        } catch (RuntimeException unavailable) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "n8n manifest unavailable");
        }
        if (!target.equals(manifest.get("handler")) || !revision.equals(manifest.get("revision")))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "n8n deployment changed");
        // A replacement between validation and dispatch must not accept the old request.
        return base.resolve(target + "/" + revision.substring("sha256:".length()));
    }

    private String post(URI endpoint, Map<String, ?> body) {
        return http.execute(
                endpoint,
                HttpMethod.POST,
                request -> {
                    request.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    request.getHeaders().setBearerAuth(connection.token());
                    byte[] payload = JSON.toJSONBytes(body);
                    request.getHeaders().setContentLength(payload.length);
                    request.getBody().write(payload);
                },
                response -> {
                    if (response.getStatusCode().value() != 200)
                        throw new IllegalStateException("n8n execution unconfirmed");
                    byte[] data = response.getBody().readNBytes(65537);
                    String json = new String(data, StandardCharsets.UTF_8);
                    if (data.length > 65536 || !JSON.isValidObject(json))
                        throw new IllegalStateException("Invalid n8n webhook response");
                    return json;
                });
    }
}

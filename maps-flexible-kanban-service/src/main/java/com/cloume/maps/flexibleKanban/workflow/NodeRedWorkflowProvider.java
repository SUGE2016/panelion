package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.UserRepository;
import com.cloume.maps.flexibleKanban.handler.HandlerDescriptor;
import com.cloume.maps.flexibleKanban.handler.ScopedHandlerAdapter;
import com.cloume.maps.flexibleKanban.handler.EventResult;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter;
import com.cloume.maps.flexibleKanban.workflow.routing.RequestContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "kanban.workflow.type", havingValue = "nodered")
public class NodeRedWorkflowProvider extends AbstractWorkflowProvider implements ScopedHandlerAdapter {

    private final RestTemplate http;

    @Autowired
    private UserRepository users;

    @Value("${kanban.workflow.routing.engine-user:nodered}")
    private String engineUser;

    @Value("${kanban.workflow.nodered.base-url:}")
    private String baseUrl;

    @Value("${kanban.workflow.nodered.token:}")
    private String token;

    @Value("${kanban.workflow.nodered.start-url:}")
    private String startUrl;

    NodeRedWorkflowProvider(RestTemplate restTemplate, UserRepository users, String engineUser,
            String startUrl, String token) {
        this(restTemplate);
        this.users = users;
        this.engineUser = engineUser;
        this.startUrl = startUrl;
        this.token = token;
        validateEndpoint();
    }

    @Autowired
    public NodeRedWorkflowProvider(RestTemplate restTemplate) {
        super(restTemplate);
        var factory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory() {
                    @Override
                    protected void prepareConnection(
                            java.net.HttpURLConnection connection, String method)
                            throws java.io.IOException {
                        super.prepareConnection(connection, method);
                        connection.setInstanceFollowRedirects(false);
                    }
                };
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        this.http = new RestTemplate(factory);
    }

    @Override
    public List<JSONObject> listHandlers() {
        List<JSONObject> out = new ArrayList<JSONObject>();
        for (JSONObject node : listEntries()) {
            boolean event = "panelion-event".equals(node.getString("type"));
            String target = node.getString(event ? "handlerId" : "id");
            JSONObject handler = new JSONObject();
            handler.put("name", target);
            String title = node.getString(event ? "name" : "label");
            handler.put("title", title == null || title.isEmpty() ? target : title);
            copyPorts(node, handler);
            copyPorts(portsFromInfo(node.getString("info")), handler);
            copyPorts(portsFromEnv(node.getJSONArray("env")), handler);
            if (event) handler.put("handlerId", target);
            out.add(handler);
        }
        return out;
    }

    @Override
    public int start(String handler, EventVo event, JSONObject args) {
        if (!postJson(startUrl, token, WorkflowStart.body(handler, event, args))) {
            log.warn("kanban.workflow.nodered.start-url empty, skip nodered start");
            return EventResult.EXECUTE_FAILED;
        }
        log.info("workflow nodered start handler={}", handler);
        return 0;
    }

    @Override
    public Prepared prepare(HandlerDescriptor handler, JSONObject config) {
        if (startUrl == null || startUrl.isBlank() || users.findByUserName(engineUser) == null)
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Configure workflow endpoint and engine account");
        validateEndpoint();
        return prepareDispatch(handler, config);
    }

    private void validateEndpoint() {
        if (startUrl == null || startUrl.isBlank())
            throw new IllegalArgumentException("Missing Node-RED start URL");
        URI uri;
        try {
            uri = URI.create(startUrl);
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Invalid configured workflow endpoint");
        }
        if (uri.getHost() == null || !Set.of("http", "https").contains(uri.getScheme())
                || uri.getUserInfo() != null
                || uri.getRawQuery() != null
                || uri.getFragment() != null)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Invalid configured workflow endpoint");
    }

    private JSONObject inspect(String path, String target) {
        var headers = new HttpHeaders();
        if (token != null && !token.isBlank()) headers.setBearerAuth(token);
        String url = startUrl + path + "handler=" + java.net.URLEncoder.encode(target, StandardCharsets.UTF_8);
        return http.execute(url, HttpMethod.GET,
            request -> request.getHeaders().putAll(headers),
            response -> {
                if (response.getStatusCode().value() != 200)
                    throw new java.io.IOException("Workflow metadata unavailable");
                byte[] bytes = response.getBody().readNBytes(4097);
                if (bytes.length > 4096) throw new java.io.IOException("Workflow metadata too large");
                return JSON.parseObject(new String(bytes, StandardCharsets.UTF_8));
            });
    }

    private Prepared prepareDispatch(HandlerDescriptor handler, JSONObject config) {
        String target = handler.executionTarget();
        String workflowRevision = config == null ? null : config.getString("workflowRevision");
        if (workflowRevision != null) {
            String actual;
            try {
                actual = inspect("/manifest?", target).getString("revision");
            } catch (RuntimeException unavailable) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Workflow manifest unavailable");
            }
            if (!workflowRevision.equals(actual))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Workflow deployment changed; verify and republish");
        }
        return new Prepared(engineUser, (context, input, ticket, reply) ->
                send(handler, workflowRevision, context, input, ticket), new Control() {
            public String destination() { return startUrl; }

            public Confirmation verify(RequestContext context) {
                if (token == null || token.isBlank()) return Confirmation.UNKNOWN;
                try {
                    var proof = inspect("/status?executionId=" + context.executionId() + "&", target);
                    if (Boolean.TRUE.equals(proof.get("accepted"))
                            && target.equals(proof.get("handler"))
                            && context.executionId().equals(proof.get("executionId"))
                            && context.requestId().equals(proof.get("requestId")))
                        return Confirmation.ACCEPTED;
                } catch (RuntimeException unavailable) {
                    // A missing or unreachable runtime cannot prove the request was never received.
                }
                return Confirmation.UNKNOWN;
            }
        });
    }

    private void send(HandlerDescriptor handler, String workflowRevision, RequestContext context,
                      JSONObject data, ReplyRouter.Dispatch dispatch) {
        var source = context.source();
        JSONObject payload = new JSONObject();
        payload.put("contractVersion", "2");
        payload.put("workflowRevision", workflowRevision);
        payload.put("handler", handler.executionTarget());
        payload.put(
                "source",
                Map.of(
                        "appId",
                        source.appId(),
                        "pageId",
                        source.pageId(),
                        "widgetId",
                        source.widgetId(),
                        "revision",
                        source.revision(),
                        "bindingId",
                        context.bindingId()));
        payload.put("executionId", context.executionId());
        payload.put("requestId", context.requestId());
        payload.put("data", data);
        payload.put("callbackKey", dispatch.capability());
        payload.put("outputs", context.outputs().keySet());
        payload.put("deadline", context.deadline().toString());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null && !token.isBlank()) headers.setBearerAuth(token);
        try {
            http.execute(startUrl, HttpMethod.POST,
                    http.httpEntityCallback(new HttpEntity<>(payload.toJSONString(), headers)), response -> {
                if (response.getStatusCode().value() != 202)
                    throw new java.io.IOException("Unexpected workflow acknowledgement");
                byte[] bytes = response.getBody().readNBytes(4097);
                // Legacy gateways acknowledge with an empty 202. The plugin sends accepted=true.
                if (bytes.length > 4096 || (bytes.length > 0 && !Boolean.TRUE.equals(
                        JSON.parseObject(new String(bytes, StandardCharsets.UTF_8)).get("accepted"))))
                    throw new java.io.IOException("Invalid workflow acknowledgement");
                return null;
            });
        } catch (org.springframework.web.client.HttpClientErrorException.Conflict drift) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Workflow deployment changed; verify and republish");
        }
    }

    private List<JSONObject> listEntries() {
        if (trimToNull(baseUrl) == null) {
            return new ArrayList<JSONObject>();
        }
        var nodes = objectsOf(rowsOf(getJson(trimSlash(baseUrl) + "/flows", token), "flows"));
        Map<String, List<JSONObject>> events = new HashMap<>();
        for (var node : nodes) {
            if ("panelion-event".equals(node.getString("type"))) {
                events.computeIfAbsent(node.getString("z"), key -> new ArrayList<>()).add(node);
            }
        }
        List<JSONObject> entries = new ArrayList<>();
        for (JSONObject node : nodes) {
            if (!"tab".equals(node.getString("type"))) {
                continue;
            }
            if (Boolean.TRUE.equals(node.getBoolean("disabled"))) {
                continue;
            }
            if (node.getString("id") == null || node.getString("id").isEmpty()) {
                continue;
            }
            // Preserve metadata-only tabs and the tab target of an existing unkeyed Event.
            var children = events.get(node.getString("id"));
            if (children == null) {
                entries.add(node);
                continue;
            }
            for (var event : children) {
                if (Boolean.TRUE.equals(event.getBoolean("d"))) continue;
                String id = event.getString("handlerId");
                entries.add(id == null || id.isEmpty() ? node : event);
            }
        }
        return entries;
    }
}

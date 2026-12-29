package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.UserRepository;
import com.cloume.maps.flexibleKanban.handler.HandlerDescriptor;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Optional named connections alongside the existing default WorkflowProvider. */
@Component
@EnableConfigurationProperties(WorkflowEngines.Settings.class)
public final class WorkflowEngines {
    @ConfigurationProperties("kanban.workflow")
    public record Settings(List<Connection> connections) {}

    public record Connection(
            String id,
            String type,
            String startUrl,
            String engineUser,
            String token,
            Map<String, String> handlers) {
        @Override
        public String toString() {
            return "Connection[" + id + "]";
        }
    }

    private final List<WorkflowEngine> engines;
    private final Set<String> executionUsers = new HashSet<>();

    public WorkflowEngines(
            Settings settings,
            List<WorkflowEngine> extensions,
            RestTemplate http,
            UserRepository users) {
        var all = new ArrayList<>(extensions);
        if (settings.connections() != null) {
            for (Connection c : settings.connections()) {
                if (c == null || c.type() == null)
                    throw new IllegalArgumentException("Workflow engine type required");
                switch (c.type()) {
                    case "nodered" -> {
                        all.add(new NodeRedConnection(c, http, users));
                        executionUsers.add(c.engineUser());
                    }
                    case "n8n" ->
                            all.add(
                                    c.startUrl() == null
                                            ? new WorkflowEngine.Stub(c.id())
                                            : new N8nConnection(c));
                    case "zeebe" -> all.add(new WorkflowEngine.Stub(c.id()));
                    default -> throw new IllegalArgumentException("Unknown workflow engine type");
                }
            }
        }
        var ids = new HashSet<String>();
        for (var engine : all) {
            String id = engine.connectionId();
            if (id == null
                    || !id.matches("[a-z][a-z0-9-]{0,47}")
                    || id.equals("default")
                    || id.equals("platform")
                    || !ids.add(id))
                throw new IllegalArgumentException("Invalid or duplicate workflow connection");
        }
        engines = List.copyOf(all);
    }

    public List<WorkflowEngine> all() {
        return engines;
    }

    public boolean isExecutionUser(String name) {
        return executionUsers.contains(name);
    }

    static List<HandlerDescriptor> mappedHandlers(Connection c) {
        if (c.handlers() == null || c.handlers().isEmpty())
            throw new IllegalArgumentException("Missing workflow handlers");
        return c.handlers().entrySet().stream()
                .map(
                        e -> {
                            String target = e.getValue();
                            if (target == null
                                    || !UUID.fromString(target).toString().equals(target)
                                    || !e.getKey().matches("[a-zA-Z][a-zA-Z0-9_-]{0,63}"))
                                throw new IllegalArgumentException(
                                        "Invalid workflow handler mapping");
                            JSONObject item = new JSONObject();
                            item.put("name", target);
                            item.put("handlerId", target);
                            item.put("handlerName", e.getKey());
                            item.put("title", e.getKey());
                            return HandlerDescriptor.workflow(item);
                        })
                .toList();
    }

    private static final class NodeRedConnection implements WorkflowEngine {
        private final String id;
        private final List<HandlerDescriptor> handlers;
        private final NodeRedWorkflowProvider provider;

        NodeRedConnection(Connection c, RestTemplate http, UserRepository users) {
            if (c.engineUser() == null
                    || c.engineUser().isBlank()
                    || c.token() == null
                    || c.token().isBlank()
                    || c.handlers() == null
                    || c.handlers().isEmpty())
                throw new IllegalArgumentException(
                        "Node-RED requires an execution user, ingress token and handlers");
            id = c.id();
            provider =
                    new NodeRedWorkflowProvider(
                            http, users, c.engineUser(), c.startUrl(), c.token());
            handlers = mappedHandlers(c);
        }

        public String connectionId() {
            return id;
        }

        public List<HandlerDescriptor> handlers() {
            return handlers;
        }

        public Set<Capability> capabilities() {
            return Set.of(Capability.START, Capability.REVISION_GUARD, Capability.STATUS);
        }

        public Prepared prepare(HandlerDescriptor handler, JSONObject config) {
            return provider.prepare(handler, config);
        }
    }
}

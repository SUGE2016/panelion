package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.security.access.AppAccess.HandlerScope;
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;
import com.cloume.maps.flexibleKanban.workflow.WorkflowEngines;
import com.cloume.maps.flexibleKanban.workflow.WorkflowEngine;
import com.cloume.maps.flexibleKanban.workflow.routing.WorkflowSchema;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntBiFunction;
import java.util.stream.Stream;

@Component
public class HandlerRegistry {

    @Autowired
    private WorkflowProvider workflowProvider;

    @Autowired
    private WorkflowEngines engines;

    public boolean isExecutionUser(String subject) {
        return engines != null && engines.isExecutionUser(subject);
    }

    @Autowired
    private AppAccess access;

    public List<HandlerDescriptor> listForApp(String appId) {
        var scope = access.handlerScope(appId);
        var catalog = catalog();
        return catalog.entries.stream().filter(h -> catalog.grant(scope, h) != null).toList();
    }

    @Autowired(required = false)
    private List<ServiceHandler> serviceHandlers = Collections.emptyList();

    public List<HandlerDescriptor> list() {
        return catalog().entries;
    }

    public Catalog catalog() {
        try {
            return buildCatalog();
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid handler contract", invalid);
        }
    }

    private Catalog buildCatalog() {
        Map<HandlerDescriptor, Adapter> adapters = new LinkedHashMap<>();
        var client = new Adapter((event, route) -> EventResult.OK, null);
        adapters.put(HandlerDescriptor.of("navigate", "跳转页面", "platform", "client", "pageId"), client);
        adapters.put(HandlerDescriptor.of("refresh", "刷新元件", "platform", "client", "targets"), client);
        for (ServiceHandler handler : serviceHandlers) {
            if (handler == null) continue;
            var descriptor = handler.descriptor();
            if (descriptor == null) continue;
            var copy = new HandlerDescriptor();
            org.springframework.beans.BeanUtils.copyProperties(descriptor, copy);
            adapters.put(copy, new Adapter(handler::execute, handler instanceof ScopedHandlerAdapter scoped ? scoped : null));
        }
        for (JSONObject item : workflowProvider.listHandlers()) {
            var flow = HandlerDescriptor.workflow(item);
            if (flow == null) continue;
            adapters.put(flow, new Adapter((event, route) ->
                    workflowProvider.start(flow.executionTarget(), event, parseArgs(route)),
                    workflowProvider instanceof ScopedHandlerAdapter scoped ? scoped : null));
        }
        if (engines != null) {
            for (var engine : engines.all()) {
                if (!engine.capabilities().contains(WorkflowEngine.Capability.START)) continue;
                var capabilities = engine.capabilities().stream().map(Enum::name).sorted().toList();
                for (var descriptor : engine.handlers()) {
                    var flow = descriptor.forEngine(engine.connectionId(), capabilities);
                    adapters.put(flow, new Adapter((event, route) -> EventResult.EXECUTE_FAILED, engine));
                }
            }
        }
        adapters.keySet().removeIf(h -> h.getName() == null || h.getName().isBlank());
        return new Catalog(adapters);
    }

    private record Adapter(ToIntBiFunction<EventVo, PageRoute> event, ScopedHandlerAdapter scoped) {}

    public static final class Catalog {
        private final Map<HandlerDescriptor, Adapter> adapters;
        private final List<HandlerDescriptor> entries;
        private final Map<String, HandlerDescriptor> refs = new LinkedHashMap<>();
        private final Set<String> ambiguous = new HashSet<>();

        private Catalog(Map<HandlerDescriptor, Adapter> adapters) {
            this.adapters = adapters;
            this.entries = List.copyOf(adapters.keySet());
            for (var h : entries) {
                h.validateContract();
                if (h.getNamespace().isBlank() || !isUuid(h.getId()))
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid handler identity");
                for (String key : List.of(h.getId(), h.getQualifiedName())) {
                    if (refs.putIfAbsent(key, h) != null)
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate handler: " + key);
                }
            }
            for (var h : entries) {
                // An unqualified legacy grant must never select a new connection.
                if (h.requiresScopedDispatch()) continue;
                for (String alias : List.of(h.getName(), h.executionTarget())) {
                    var previous = refs.putIfAbsent(alias, h);
                    if (previous != null && previous != h) {
                        if (isUuid(alias))
                            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate handler ID");
                        ambiguous.add(alias);
                    }
                }
            }
            for (var h : entries) {
                if (h.requiresScopedDispatch()) {
                    h.aliases(List.of());
                    continue;
                }
                h.aliases(Stream.of(h.getQualifiedName(), h.getName(), h.executionTarget())
                        .distinct().filter(key -> !ambiguous.contains(key)).toList());
            }
        }

        private static boolean isUuid(String key) {
            try {
                return UUID.fromString(key).toString().equals(key);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }

        public HandlerDescriptor resolve(String ref) {
            if (ambiguous.contains(ref))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Ambiguous handler: " + ref);
            return refs.get(ref);
        }

        public String grant(HandlerScope scope, HandlerDescriptor h) {
            if (scope.allows(h.getId())) return h.getId();
            for (String alias : h.getAliases()) {
                if (scope.allows(alias)) return alias;
            }
            return null;
        }

        public HandlerDescriptor require(HandlerScope scope, String ref) {
            var h = resolve(ref);
            if (h == null) {
                scope.require(ref);
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown handler: " + ref);
            }
            if (grant(scope, h) == null) AppAccess.deny();
            return h;
        }

        public ScopedHandlerAdapter.Prepared prepare(HandlerDescriptor h, JSONObject config) {
            var adapter = adapters.get(h).scoped();
            if (adapter == null || !h.matchesSnapshot(config))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Incompatible handler contract or adapter");
            if (adapter instanceof WorkflowEngine engine && config != null
                    && config.containsKey("workflowRevision")
                    && !engine.capabilities().contains(WorkflowEngine.Capability.REVISION_GUARD))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Engine cannot verify the pinned revision");
            return adapter.prepare(h, config);
        }

        public Set<String> allowedRefs(HandlerScope scope) {
            Set<String> ids = new HashSet<>();
            refs.forEach((key, h) -> {
                if (!ambiguous.contains(key) && grant(scope, h) != null) ids.add(key);
            });
            return ids;
        }
    }

    public HandlerDescriptor resolve(String name) {
        return name == null || name.isBlank() ? null : catalog().resolve(name);
    }

    public int execute(EventVo event, PageRoute route) {
        if (route != null && Boolean.FALSE.equals(route.getEnabled())) {
            return EventResult.OK;
        }
        if (route == null || route.getHandler() == null) return EventResult.HANDLER_MISSING;
        var catalog = catalog();
        HandlerDescriptor descriptor = catalog.resolve(route.getHandler());
        if (descriptor == null) {
            return EventResult.HANDLER_MISSING;
        }
        if (catalog.grant(access.handlerScope(route.getAppId()), descriptor) == null) AppAccess.deny();
        var config = parseArgs(route);
        if (descriptor.requiresScopedDispatch() || descriptor.getOutputSchemas() != null || config.containsKey("outputSchemas"))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Use a scoped request for typed outputs");
        Object input = event.getData() == null ? new JSONObject() : event.getData();
        for (Object schema : new Object[]{descriptor.getInputSchema(), config.get("inputSchema")}) {
            if (schema != null && !WorkflowSchema.accepts(schema, input))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid handler input");
        }
        return catalog.adapters.get(descriptor).event().applyAsInt(event, route);
    }

    private static JSONObject parseArgs(PageRoute route) {
        if (route == null || route.getDataString() == null || route.getDataString().isEmpty()) {
            return new JSONObject();
        }
        try {
            JSONObject parsed = JSONObject.parseObject(route.getDataString());
            return parsed == null ? new JSONObject() : parsed;
        } catch (Exception e) {
            return new JSONObject();
        }
    }
}

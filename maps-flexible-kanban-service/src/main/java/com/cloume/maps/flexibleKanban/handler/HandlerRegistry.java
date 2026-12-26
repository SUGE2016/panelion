package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.security.access.AppAccess.HandlerScope;
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@Component
public class HandlerRegistry {

    @Autowired
    private WorkflowProvider workflowProvider;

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
        List<HandlerDescriptor> out = new ArrayList<>();
        out.add(HandlerDescriptor.of("navigate", "跳转页面", "platform", "client", "pageId"));
        out.add(HandlerDescriptor.of("refresh", "刷新元件", "platform", "client", "targets"));
        for (ServiceHandler handler : serviceHandlers) {
            if (handler == null) continue;
            var descriptor = handler.descriptor();
            if (descriptor == null) continue;
            var copy = new HandlerDescriptor();
            org.springframework.beans.BeanUtils.copyProperties(descriptor, copy);
            out.add(copy);
        }
        for (JSONObject item : workflowProvider.listHandlers()) {
            out.add(HandlerDescriptor.workflow(item));
        }
        out.removeIf(h -> h == null || h.getName() == null || h.getName().isBlank());
        return new Catalog(out);
    }

    public static final class Catalog {
        private final List<HandlerDescriptor> entries;
        private final Map<String, HandlerDescriptor> refs = new LinkedHashMap<>();
        private final Set<String> ambiguous = new HashSet<>();

        private Catalog(List<HandlerDescriptor> entries) {
            this.entries = List.copyOf(entries);
            for (var h : entries) {
                if (h.getNamespace().isBlank() || !isUuid(h.getId()))
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid handler identity");
                for (String key : List.of(h.getId(), h.getQualifiedName())) {
                    if (refs.putIfAbsent(key, h) != null)
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate handler: " + key);
                }
            }
            for (var h : entries) {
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

        public Set<String> allowedRefs(HandlerScope scope) {
            Set<String> ids = new HashSet<>();
            refs.forEach((key, h) -> {
                if (!ambiguous.contains(key) && grant(scope, h) != null) ids.add(key);
            });
            return ids;
        }
    }

    public void requireRegistered(Set<String> names, HandlerScope scope) {
        if (names.isEmpty()) return;
        var catalog = catalog();
        for (String name : names) catalog.require(scope, name);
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
        if ("client".equals(descriptor.getExec())) {
            return EventResult.OK;
        }
        if ("server".equals(descriptor.getExec())) {
            ServiceHandler handler = findService(descriptor.getId());
            if (handler == null) {
                return EventResult.HANDLER_MISSING;
            }
            return handler.execute(event, route);
        }
        if (!"workflow".equals(descriptor.getExec())) return EventResult.HANDLER_MISSING;
        JSONObject args = parseArgs(route);
        return workflowProvider.start(descriptor.executionTarget(), event, args);
    }

    private ServiceHandler findService(String id) {
        if (serviceHandlers == null) {
            return null;
        }
        for (ServiceHandler handler : serviceHandlers) {
            if (handler != null && handler.descriptor() != null && id.equals(handler.descriptor().getId())) {
                return handler;
            }
        }
        return null;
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

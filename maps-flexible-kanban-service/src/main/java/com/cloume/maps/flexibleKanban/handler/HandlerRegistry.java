package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

@Component
public class HandlerRegistry {

    @Autowired
    private WorkflowProvider workflowProvider;

    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppAccess access;

    public List<HandlerDescriptor> listForApp(String appId) {
        var scope = access.handlerScope(appId);
        return List.copyOf(catalog(scope::allows).values());
    }

    @Autowired(required = false)
    private List<ServiceHandler> serviceHandlers = Collections.emptyList();

    public List<HandlerDescriptor> list() {
        return List.copyOf(catalog(name -> true).values());
    }

    private Map<String, HandlerDescriptor> catalog(Predicate<String> include) {
        List<HandlerDescriptor> out = new ArrayList<HandlerDescriptor>();
        out.add(HandlerDescriptor.of("navigate", "跳转页面", "platform", "client", "pageId"));
        out.add(HandlerDescriptor.of("refresh", "刷新元件", "platform", "client", "targets"));
        if (serviceHandlers != null) {
            for (ServiceHandler handler : serviceHandlers) {
                if (handler != null && handler.descriptor() != null) {
                    out.add(handler.descriptor());
                }
            }
        }
        for (JSONObject item : workflowProvider.listHandlers()) {
            HandlerDescriptor descriptor = HandlerDescriptor.workflow(item);
            if (descriptor != null) {
                out.add(descriptor);
            }
        }
        Map<String, HandlerDescriptor> registered = new LinkedHashMap<>();
        for (HandlerDescriptor descriptor : out) {
            String name = descriptor.getName();
            if (name == null || name.isBlank() || !include.test(name)) continue;
            if (registered.putIfAbsent(name, descriptor) != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate handler: " + name);
            }
        }
        return registered;
    }

    public void requireRegistered(Set<String> names) {
        if (names.isEmpty()) return;
        var registered = catalog(names::contains);
        for (String name : names) {
            if (!registered.containsKey(name)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown handler: " + name);
            }
        }
    }

    public HandlerDescriptor resolve(String name) {
        return name == null || name.isBlank() ? null : catalog(name::equals).get(name);
    }

    public int execute(EventVo event, PageRoute route) {
        if (route != null && Boolean.FALSE.equals(route.getEnabled())) {
            return EventResult.OK;
        }
        HandlerDescriptor descriptor = resolve(route == null ? null : route.getHandler());
        if (descriptor == null) {
            return EventResult.HANDLER_MISSING;
        }
        access.handlerScope(route.getAppId()).require(descriptor.getName());
        if ("client".equals(descriptor.getExec())) {
            return EventResult.OK;
        }
        if ("server".equals(descriptor.getExec())) {
            ServiceHandler handler = findService(descriptor.getName());
            if (handler == null) {
                return EventResult.HANDLER_MISSING;
            }
            return handler.execute(event, route);
        }
        if (!"workflow".equals(descriptor.getExec())) return EventResult.HANDLER_MISSING;
        JSONObject args = parseArgs(route);
        return workflowProvider.start(descriptor.getName(), event, args);
    }

    private ServiceHandler findService(String name) {
        if (serviceHandlers == null) {
            return null;
        }
        for (ServiceHandler handler : serviceHandlers) {
            if (handler != null && handler.descriptor() != null && name.equals(handler.descriptor().getName())) {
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

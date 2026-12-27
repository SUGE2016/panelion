package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
public class HandlerRegistry {

    @Autowired
    private WorkflowProvider workflowProvider;

    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppAccess access;

    public List<HandlerDescriptor> listForApp(String appId) {
        var scope = access.handlerScope(appId);
        return list().stream().filter(h -> scope.allows(h.getName())).toList();
    }

    @Autowired(required = false)
    private List<ServiceHandler> serviceHandlers = Collections.emptyList();

    public List<HandlerDescriptor> list() {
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
        return out;
    }

    public HandlerDescriptor resolve(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        if ("navigate".equals(name)) {
            return HandlerDescriptor.of("navigate", "跳转页面", "platform", "client", "pageId");
        }
        if ("refresh".equals(name)) {
            return HandlerDescriptor.of("refresh", "刷新元件", "platform", "client", "targets");
        }
        for (ServiceHandler handler : serviceHandlers == null ? Collections.<ServiceHandler>emptyList() : serviceHandlers) {
            if (handler != null && handler.descriptor() != null && name.equals(handler.descriptor().getName())) {
                return handler.descriptor();
            }
        }
        return HandlerDescriptor.workflow(name, name);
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

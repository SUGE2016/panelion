package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;

import java.util.*;

/**
 * Map local ports to the same logical IDs as registered handlers. Never trust instance data for
 * IDs.
 */
public final class WidgetPorts {
    private WidgetPorts() {}

    public static Map<String, String> ids(Widget widget) {
        Map<String, String> ids = new LinkedHashMap<>();
        if (widget == null || Boolean.TRUE.equals(widget.getIsRemoved())) return ids;
        JSONObject events = JSON.parseObject(widget.getEventsString());
        if (events == null || !(events.get("listens") instanceof JSONArray ports)) return ids;
        for (Object item : ports) {
            String name =
                    item instanceof JSONObject port
                            ? port.getString("name")
                            : item instanceof String s ? s : null;
            if (name == null || name.isBlank()) continue;
            String id = item instanceof JSONObject port ? port.getString("handlerId") : null;
            ids.put(name, id == null || id.isBlank() ? widget.getId() + "." + name : id);
        }
        return ids;
    }

    public static void require(AppAccess.HandlerScope scope, Widget widget, JSONObject data) {
        if (scope.shared() || data == null || !data.containsKey("localInputs")) return;
        var ids = ids(widget);
        if (!(data.get("localInputs") instanceof List<?> inputs)) {
            AppAccess.deny();
            return;
        }
        for (Object item : inputs)
            scope.require(item instanceof Map<?, ?> input ? ids.get(input.get("port")) : null);
    }

    public static void filter(
            AppAccess.HandlerScope scope, JSONObject component, boolean published) {
        JSONObject ids = component.getJSONObject("inputHandlerIds");
        if (ids == null) ids = new JSONObject();
        ids.entrySet().removeIf(e -> !scope.allows((String) e.getValue()));
        component.put("inputHandlerIds", ids);
        if (published && component.get("localInputs") instanceof List<?> inputs) {
            var allowed = ids.keySet();
            inputs.removeIf(
                    item ->
                            !(item instanceof Map<?, ?> input)
                                    || !allowed.contains(input.get("port")));
        }
    }
}

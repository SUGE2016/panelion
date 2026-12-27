package com.cloume.maps.flexibleKanban.service.Impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.handler.WidgetPorts;
import com.cloume.maps.flexibleKanban.model.PanelWidgetRelation;
import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Validate local subscriptions against this page's instances and the widget catalog only. */
final class LocalInputs {
    private final Map<String, PanelWidgetRelation> instances = new HashMap<>();
    private final Map<String, JSONObject> catalog = new HashMap<>();
    private final Function<String, Widget> load;

    LocalInputs(Function<String, Widget> load) {
        this.load = load;
    }

    void validate(List<PanelWidgetRelation> rows, AppAccess.HandlerScope scope) {
        for (PanelWidgetRelation row : rows) {
            if (!Boolean.TRUE.equals(row.getIsRemoved())) instances.put(row.getId(), row);
        }
        for (PanelWidgetRelation target : instances.values()) {
            JSONObject data = JSON.parseObject(target.getDataString());
            if (data == null || !data.containsKey("localInputs")) continue;
            if (!(data.get("localInputs") instanceof JSONArray inputs))
                throw invalid(target, "绑定必须为数组");
            if (!scope.shared()) WidgetPorts.require(scope, load.apply(target.getWidgetId()), data);
            Set<String> seen = new HashSet<>();
            for (Object part : inputs) {
                if (!(part instanceof JSONObject input)) throw invalid(target, "绑定格式错误");
                PanelWidgetRelation source = instances.get(input.get("source"));
                if (source == null || source == target) throw invalid(target, "来源必须为同页其他元件");
                if (!(input.get("event") instanceof String event)
                        || !declares(source, "emits", event)) throw invalid(target, "来源未声明该事件");
                if (!(input.get("port") instanceof String port)
                        || !declares(target, "listens", port)
                        || declares(target, "emits", port)) throw invalid(target, "输入端口未声明或与输出重名");
                if (!seen.add(port)) throw invalid(target, "同一端口重复绑定");
                Object mode = input.get("mode");
                if (!"value".equals(mode) && !"signal".equals(mode))
                    throw invalid(target, "请指定 value 或 signal");
                if (input.containsKey("replay") && !(input.get("replay") instanceof Boolean))
                    throw invalid(target, "replay 必须为布尔值");
                if ("signal".equals(mode) && Boolean.TRUE.equals(input.get("replay")))
                    throw invalid(target, "操作信号禁止回放");
            }
        }
    }

    private boolean declares(PanelWidgetRelation row, String key, String name) {
        if (name.isBlank() || name.startsWith("hook:") || name.startsWith("update:")) return false;
        JSONObject meta =
                catalog.computeIfAbsent(
                        row.getWidgetId(),
                        id -> {
                            Widget widget = load.apply(id);
                            return widget == null || Boolean.TRUE.equals(widget.getIsRemoved())
                                    ? null
                                    : JSON.parseObject(widget.getEventsString());
                        });
        if (meta == null || !(meta.get(key) instanceof JSONArray items)) return false;
        for (Object item : items) {
            if (name.equals(item instanceof JSONObject obj ? obj.get("name") : item)) return true;
        }
        return false;
    }

    private IllegalArgumentException invalid(PanelWidgetRelation row, String reason) {
        return new IllegalArgumentException("元件 " + row.getId() + " 本地输入配置无效，" + reason);
    }
}

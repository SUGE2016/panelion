package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;

/**
 * Canonical body kanban-service sends to any WorkflowProvider.
 * Implementations may translate; callers must not add engine fields.
 */
public final class WorkflowStart {

    private WorkflowStart() {
    }

    public static JSONObject body(String handler, EventVo event, JSONObject args) {
        JSONObject payload = new JSONObject();
        payload.put("handler", handler);
        payload.put("event", event);
        payload.put("args", args == null ? new JSONObject() : args);
        return payload;
    }
}

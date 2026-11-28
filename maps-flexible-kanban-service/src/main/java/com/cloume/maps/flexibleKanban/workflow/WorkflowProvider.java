package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;

import java.util.List;

/**
 * Pluggable executor. The browser only POSTs events; this starts work and
 * results come back through {@link WorkflowResultPublisher} → SSE.
 */
public interface WorkflowProvider {

    /**
     * Normalized catalog for the handler registry:
     * [{ name, title, args?, inputs?, outputs? }].
     * Provider-specific sources (Node-RED tab, BPMN catalog, …) must map into this shape;
     * Java must not invent ports.
     */
    List<JSONObject> listHandlers();

    Object listDefinitions();

    Object listVersions(String definitionId);

    int start(String handler, EventVo event, JSONObject args);
}

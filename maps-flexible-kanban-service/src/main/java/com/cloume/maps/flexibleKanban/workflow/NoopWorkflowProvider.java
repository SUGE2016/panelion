package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
@ConditionalOnProperty(name = "kanban.workflow.type", havingValue = "noop", matchIfMissing = true)
public class NoopWorkflowProvider implements WorkflowProvider {

    private static final Logger log = LoggerFactory.getLogger(NoopWorkflowProvider.class);

    @Override
    public List<JSONObject> listHandlers() {
        return Collections.emptyList();
    }

    @Override
    public Object listDefinitions() {
        return Collections.emptyList();
    }

    @Override
    public Object listVersions(String definitionId) {
        return Collections.emptyList();
    }

    @Override
    public int start(String handler, EventVo event, JSONObject args) {
        log.info("no workflow provider, skip start handler={} eventName={}",
                handler, event == null ? null : event.getEventName());
        return 0;
    }
}

package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.WorkflowRecord;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Executor → 账本 → 在线页面。结果 eventName / data 由流程回调决定，不查触发绑定的 targets。
 */
@Component
public class WorkflowResultPublisher {

    @Autowired
    private WorkflowFeed feed;

    public WorkflowRecord publish(JSONObject callback) {
        return feed.accept(callback);
    }
}

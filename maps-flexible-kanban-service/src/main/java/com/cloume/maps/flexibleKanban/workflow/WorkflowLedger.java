package com.cloume.maps.flexibleKanban.workflow;

import com.cloume.maps.flexibleKanban.model.WorkflowRecord;

import java.util.List;

/**
 * 回调账本。现在写在看板自己的库里，以后可以换成别的实现。
 */
public interface WorkflowLedger {

    WorkflowRecord append(String eventName, String instanceId, String appId, String body);

    List<WorkflowRecord> list(long afterSeq, int limit);

    List<WorkflowRecord> latest();
}

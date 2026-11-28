package com.cloume.maps.flexibleKanban.workflow;

import com.cloume.maps.flexibleKanban.dao.WorkflowRecordRepository;
import com.cloume.maps.flexibleKanban.model.WorkflowRecord;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class JpaWorkflowLedger implements WorkflowLedger {

    private final WorkflowRecordRepository records;

    public JpaWorkflowLedger(WorkflowRecordRepository records) {
        this.records = records;
    }

    @Override
    @Transactional
    public WorkflowRecord append(String eventName, String instanceId, String appId, String body) {
        WorkflowRecord row = new WorkflowRecord();
        row.setReceivedAt(System.currentTimeMillis());
        row.setEventName(eventName);
        row.setInstanceId(instanceId);
        row.setAppId(appId);
        row.setBody(body);
        return records.save(row);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowRecord> list(long afterSeq, int limit) {
        return records.findBySeqGreaterThanOrderBySeqAsc(afterSeq, PageRequest.of(0, limit));
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkflowRecord> latest() {
        return records.findLatestPerEvent();
    }
}

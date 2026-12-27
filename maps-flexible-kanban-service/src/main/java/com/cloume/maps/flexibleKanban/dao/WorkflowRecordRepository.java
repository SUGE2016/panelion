package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.WorkflowRecord;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface WorkflowRecordRepository extends JpaRepository<WorkflowRecord, Long> {

    List<WorkflowRecord> findBySeqGreaterThanOrderBySeqAsc(Long seq, Pageable pageable);

    @Query("select r from WorkflowRecord r where r.seq in "
            + "(select max(r2.seq) from WorkflowRecord r2 group by r2.appId, r2.instanceId, r2.eventName) "
            + "order by r.seq asc")
    List<WorkflowRecord> findLatestPerEvent();
}

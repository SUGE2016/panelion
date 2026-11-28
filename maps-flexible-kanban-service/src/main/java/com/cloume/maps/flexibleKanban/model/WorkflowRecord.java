package com.cloume.maps.flexibleKanban.model;

import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 一次回调的追加记录。只插入，供历史和审计读取。
 */
@Data
@Entity
@Table(name = "workflow_record")
public class WorkflowRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long seq;

    private Long receivedAt;

    private String eventName;

    private String instanceId;

    private String appId;

    @Column(nullable = false, columnDefinition = "text")
    private String body;
}

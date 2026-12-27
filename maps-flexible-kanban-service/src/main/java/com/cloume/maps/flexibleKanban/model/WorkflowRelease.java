package com.cloume.maps.flexibleKanban.model;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Server-only, append-only snapshot. Only receipts are exposed to clients. */
@Entity
@Table(
        name = "workflow_release",
        uniqueConstraints = @UniqueConstraint(columnNames = {"app_id", "release_version"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkflowRelease {
    @Id private String requestHash;
    private String payloadHash;

    @Column(name = "app_id", nullable = false)
    private String appId;

    @Column(name = "release_version", nullable = false)
    private int releaseVersion;

    private Integer restoredFrom;
    private String actor;
    private long publishedAt;
    private String dependencyHash;

    @Column(length = 16777215, nullable = false)
    private String snapshot;

    public WorkflowRelease(
            String requestHash,
            String payloadHash,
            String appId,
            int version,
            Integer restoredFrom,
            String actor,
            String dependencyHash,
            String snapshot) {
        this.requestHash = requestHash;
        this.payloadHash = payloadHash;
        this.appId = appId;
        releaseVersion = version;
        this.restoredFrom = restoredFrom;
        this.actor = actor;
        publishedAt = System.currentTimeMillis();
        this.dependencyHash = dependencyHash;
        this.snapshot = snapshot;
    }
}

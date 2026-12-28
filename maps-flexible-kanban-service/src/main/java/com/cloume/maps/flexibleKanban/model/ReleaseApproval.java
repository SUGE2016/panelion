package com.cloume.maps.flexibleKanban.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import lombok.*;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReleaseApproval {
    @Id private String requestHash;
    private String payloadHash;
    private String appId;
    private String applicant;
    private String revision;
    private String validationDigest;
    private Integer restoredFrom;
    private long requestedAt;
    private String reviewer;
    private Long decidedAt;
    private Boolean approved;

    public ReleaseApproval(
            String requestHash,
            String payloadHash,
            String appId,
            String applicant,
            String revision,
            String validationDigest,
            Integer restoredFrom) {
        this.requestHash = requestHash;
        this.payloadHash = payloadHash;
        this.appId = appId;
        this.applicant = applicant;
        this.revision = revision;
        this.validationDigest = validationDigest;
        this.restoredFrom = restoredFrom;
        requestedAt = System.currentTimeMillis();
    }

    public void decide(String reviewer, boolean approved) {
        this.reviewer = reviewer;
        this.approved = approved;
        decidedAt = System.currentTimeMillis();
    }
}

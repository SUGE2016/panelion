package com.cloume.maps.flexibleKanban.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import lombok.*;

/** Request hashes only. Never retain widget values or workflow inputs in receipts. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class AuthoringReceipt {
    @Id private String requestHash;
    private String payloadHash;
    private String appId;
    private String resourceId;
    private String panelId;
    private String revision;
}

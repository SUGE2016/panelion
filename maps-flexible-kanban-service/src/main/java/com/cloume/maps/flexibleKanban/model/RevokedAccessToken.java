package com.cloume.maps.flexibleKanban.model;

import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * 已登出、但尚未到 exp 的 access token。所有实例共用同一张表，任一节点登出全局生效。
 * 主键是 {@code JwtUtil.revokeKey}（jti: 或 fp:），行在 exp 之后由定时清理删掉。
 */
@Entity
@Data
@NoArgsConstructor
@Table(name = "revoked_access_token", indexes = @Index(name = "idx_revoked_token_expires", columnList = "expires_at"))
public class RevokedAccessToken {

    @Id
    @Column(name = "token_key", length = 128, nullable = false)
    private String tokenKey;

    @Column(name = "expires_at", nullable = false)
    private long expiresAt;

    @Column(name = "revoked_at", nullable = false)
    private long revokedAt;

    public RevokedAccessToken(String tokenKey, long expiresAt, long revokedAt) {
        this.tokenKey = tokenKey;
        this.expiresAt = expiresAt;
        this.revokedAt = revokedAt;
    }
}

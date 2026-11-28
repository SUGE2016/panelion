package com.cloume.maps.flexibleKanban.security;

import com.cloume.maps.flexibleKanban.dao.RevokedAccessTokenRepository;
import com.cloume.maps.flexibleKanban.model.RevokedAccessToken;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 作废仍在 exp 内的 access token。按 jti（没有 jti 则按票指纹）记到过期时刻。
 * 存共享数据库 {@code revoked_access_token}，多实例一致；不在本地缓存「未作废」结果，
 * 否则 A 节点登出后 B 节点会在缓存期内继续放行。到期行由定时任务清理。
 */
@Component
@Log4j2
public class AccessTokenDenylist {

    private final RevokedAccessTokenRepository repository;

    public AccessTokenDenylist(RevokedAccessTokenRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void revoke(String key, long expiresAtMillis) {
        if (key == null || key.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (expiresAtMillis <= now) return;
        repository.save(new RevokedAccessToken(key, expiresAtMillis, now));
    }

    @Transactional(readOnly = true)
    public boolean isRevoked(String key) {
        if (key == null || key.isEmpty()) return false;
        RevokedAccessToken row = repository.findById(key).orElse(null);
        return row != null && row.getExpiresAt() > System.currentTimeMillis();
    }

    /** 每小时删掉已经自然过期的登记，表只保留仍有意义的作废票。 */
    @Scheduled(fixedDelayString = "${kanban.auth.denylist.purge-ms:3600000}", initialDelay = 60000)
    @Transactional
    public void purgeExpired() {
        int removed = repository.deleteExpired(System.currentTimeMillis());
        if (removed > 0) log.info("revoked_access_token purged {} expired rows", removed);
    }
}

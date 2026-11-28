package com.cloume.maps.flexibleKanban.security;

import com.cloume.maps.flexibleKanban.dao.RevokedAccessTokenRepository;
import com.cloume.maps.flexibleKanban.model.RevokedAccessToken;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccessTokenDenylistTest {

    /** 共享表的内存替身：两个 denylist 实例指向同一个 map，等价于两个节点共用一张表。 */
    private static RevokedAccessTokenRepository sharedTable(Map<String, RevokedAccessToken> rows) {
        RevokedAccessTokenRepository repo = mock(RevokedAccessTokenRepository.class);
        when(repo.save(any(RevokedAccessToken.class))).thenAnswer(inv -> {
            RevokedAccessToken t = inv.getArgument(0);
            rows.put(t.getTokenKey(), t);
            return t;
        });
        when(repo.findById(anyString())).thenAnswer(inv -> Optional.ofNullable(rows.get(inv.<String>getArgument(0))));
        when(repo.deleteExpired(anyLong())).thenAnswer(inv -> {
            long now = inv.getArgument(0);
            int before = rows.size();
            rows.values().removeIf(t -> t.getExpiresAt() <= now);
            return before - rows.size();
        });
        return repo;
    }

    @Test
    void revokeUntilExpiry() {
        AccessTokenDenylist list = new AccessTokenDenylist(sharedTable(new ConcurrentHashMap<>()));
        list.revoke("jti:a", System.currentTimeMillis() + 60_000);
        assertTrue(list.isRevoked("jti:a"));
        assertFalse(list.isRevoked("jti:b"));
    }

    @Test
    void expiredEntryDoesNotBlock() {
        AccessTokenDenylist list = new AccessTokenDenylist(sharedTable(new ConcurrentHashMap<>()));
        list.revoke("jti:a", System.currentTimeMillis() - 1);
        assertFalse(list.isRevoked("jti:a"));
    }

    @Test
    void revokeOnOneNodeIsSeenByAnother() {
        Map<String, RevokedAccessToken> table = new ConcurrentHashMap<>();
        AccessTokenDenylist nodeA = new AccessTokenDenylist(sharedTable(table));
        AccessTokenDenylist nodeB = new AccessTokenDenylist(sharedTable(table));
        nodeA.revoke("jti:a", System.currentTimeMillis() + 60_000);
        assertTrue(nodeB.isRevoked("jti:a"));
    }

    @Test
    void purgeDropsOnlyExpiredRows() {
        Map<String, RevokedAccessToken> table = new ConcurrentHashMap<>();
        table.put("jti:old", new RevokedAccessToken("jti:old", System.currentTimeMillis() - 1, 0));
        table.put("jti:live", new RevokedAccessToken("jti:live", System.currentTimeMillis() + 60_000, 0));
        AccessTokenDenylist list = new AccessTokenDenylist(sharedTable(table));
        list.purgeExpired();
        assertEquals(1, table.size());
        assertTrue(list.isRevoked("jti:live"));
    }

    @Test
    void issuedTokenCanBeRevokedByJti() {
        JwtUtil jwt = new JwtUtil();
        String token = jwt.generateToken("alice");
        UserDetails user = new User("alice", "x", Collections.emptyList());
        assertTrue(jwt.validateToken(token, user));

        AccessTokenDenylist list = new AccessTokenDenylist(sharedTable(new ConcurrentHashMap<>()));
        list.revoke(jwt.revokeKey(token), jwt.expirationOf(token).getTime());
        assertTrue(list.isRevoked(jwt.revokeKey(token)));
    }
}

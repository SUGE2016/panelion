package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.model.vo.AuthInfoVO;
import com.cloume.maps.flexibleKanban.security.AccessTokenDenylist;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Date;

@Service
public class AuthTokenService {

    @Resource
    private JwtUtil jwtUtil;
    @Resource
    private AccessTokenDenylist denylist;

    @Resource
    private org.springframework.context.ApplicationEventPublisher events;

    public record Revoked(String key) {}

    public AuthInfoVO issue(UserInfo userInfo) {
        return issue(userInfo, false);
    }

    public AuthInfoVO issue(UserInfo userInfo, boolean remember) {
        return issue(userInfo, remember, java.util.Set.of());
    }

    public AuthInfoVO issue(UserInfo userInfo, boolean remember, java.util.Set<String> editorApps) {
        String jwtToken = jwtUtil.generateToken(userInfo.getUserName(), remember, editorApps);
        return AuthInfoVO.builder()
                .user_id(userInfo.getId())
                .access_token(jwtToken)
                .username(userInfo.getUserName())
                .token_type("Bearer")
                .build();
    }

    public boolean parentRevoked(Object key) {
        return key != null && (!(key instanceof String id) || denylist.isRevoked(id));
    }

    public boolean isRevoked(String compactToken) {
        return denylist.isRevoked(jwtUtil.revokeKey(compactToken));
    }

    /**
     * 作废本请求带来的那张 access token。过期票视为已经结束。签名不对返回 false。
     */
    public boolean revokePresented(String authorizationHeader) {
        String token = stripBearer(authorizationHeader);
        if (token.isEmpty()) return false;
        try {
            Date exp = jwtUtil.expirationOf(token);
            long until = exp != null ? exp.getTime() : System.currentTimeMillis();
            String key = jwtUtil.revokeKey(token);
            denylist.revoke(key, until);
            events.publishEvent(new Revoked(key));
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public static String stripBearer(String authorizationHeader) {
        if (authorizationHeader == null) return "";
        String value = authorizationHeader.trim();
        if (value.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return value.substring(7).trim();
        }
        return value;
    }
}

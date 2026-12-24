package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.model.vo.AuthInfoVO;
import com.cloume.maps.flexibleKanban.security.AccessTokenDenylist;
import com.cloume.maps.flexibleKanban.utils.JwtUtil;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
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
        String jwtToken = jwtUtil.generateToken(userInfo.getUserName(), remember);
        return AuthInfoVO.builder()
                .user_id(userInfo.getId())
                .access_token(jwtToken)
                .username(userInfo.getUserName())
                .token_type("Bearer")
                .build();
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
            Date exp = jwtUtil.parseSigned(token).getExpiration();
            long until = exp != null ? exp.getTime() : System.currentTimeMillis();
            String key = jwtUtil.revokeKey(token);
            denylist.revoke(key, until);
            events.publishEvent(new Revoked(key));
            return true;
        } catch (ExpiredJwtException ex) {
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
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

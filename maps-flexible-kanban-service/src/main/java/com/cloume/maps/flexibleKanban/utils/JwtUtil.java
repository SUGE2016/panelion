package com.cloume.maps.flexibleKanban.utils;

import cn.hutool.core.util.RandomUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class JwtUtil {

    /** 普通登录。 */
    static final long SESSION_TTL_MILLIS = 10L * 60 * 60 * 1000;
    /** 记住登录。5×365 天。必须用 long，按 int 相乘会溢出。 */
    static final long REMEMBER_TTL_MILLIS = 5L * 365 * 24 * 60 * 60 * 1000;

    private String secretKey = java.util.Base64.getEncoder().encodeToString(new java.security.SecureRandom().generateSeed(32));
    private long sessionTtlMillis = SESSION_TTL_MILLIS;
    private long rememberTtlMillis = REMEMBER_TTL_MILLIS;

    @Value("${kanban.auth.secret:}")
    void setSecret(String secret) {
        if (secret != null && !secret.isBlank()) {
            secretKey = secret;
        }
    }

    @Value("${kanban.auth.token-ttl-hours:10}")
    void setTokenTtlHours(long hours) {
        if (hours > 0) {
            sessionTtlMillis = hours * 60L * 60 * 1000;
        }
    }

    @Value("${kanban.auth.remember-ttl-days:1825}")
    void setRememberTtlDays(long days) {
        if (days > 0) {
            rememberTtlMillis = days * 24L * 60 * 60 * 1000L;
        }
    }

    public Claims parseSigned(String token) {
        return Jwts.parserBuilder().setSigningKey(secretKey).build().parseClaimsJws(token).getBody();
    }

    /** 作废登记键：优先 JWT id；旧票没有 jti 时用指纹。 */
    public String revokeKey(String token) {
        try {
            String jti = parseSigned(token).getId();
            if (jti != null && !jti.isEmpty()) return "jti:" + jti;
        } catch (ExpiredJwtException ex) {
            String jti = ex.getClaims() != null ? ex.getClaims().getId() : null;
            if (jti != null && !jti.isEmpty()) return "jti:" + jti;
        } catch (JwtException | IllegalArgumentException ignored) {
        }
        return "sha:" + sha256(token);
    }

    public Date expirationOf(String token) {
        try {
            return parseSigned(token).getExpiration();
        } catch (ExpiredJwtException ex) {
            return ex.getClaims() != null ? ex.getClaims().getExpiration() : null;
        }
    }

    private static String sha256(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    // 添加提取部门ID的方法
    public Integer extractDepartmentId(String token) {
        try {
            return (Integer) Jwts.parserBuilder()
                    .setSigningKey(secretKey)
                    .build().parseClaimsJws(token)
                    .getBody()
                    .get("departmentId");
        } catch (Exception e) {
            return null;
        }
    }

    public String extractUsername(String token) {
        try {
            return Jwts.parserBuilder().setSigningKey(secretKey).build().parseClaimsJws(token).getBody().getSubject();
        }catch (Exception e){
            return null;
        }
    }

    public boolean validateToken(String token, UserDetails userDetails) {
        final String username = extractUsername(token);
        return (username.equals(userDetails.getUsername()) && !isTokenExpired(token));
    }

    private boolean isTokenExpired(String token) {
        return Jwts.parserBuilder().setSigningKey(secretKey).build().parseClaimsJws(token).getBody().getExpiration().before(new Date());
    }

    public String generateToken(String username) {
        return generateToken(username, false);
    }

    public String generateToken(String username, boolean remember) {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("jti", UUID.randomUUID().toString());
        long ttl = remember ? rememberTtlMillis : sessionTtlMillis;
        return Jwts.builder()
                .setClaims(body)
                .setSubject(username)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + ttl))
                .signWith(SignatureAlgorithm.HS256, secretKey)
                .compact();
    }


    //随机生成6位字符
    public static String randomString() {
        return RandomUtil.randomString(6);
    }
}

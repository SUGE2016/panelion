package com.cloume.maps.flexibleKanban.utils;

import cn.hutool.core.util.RandomUtil;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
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

    private JWTClaimsSet verified(String token) {
        try {
            SignedJWT signed = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(signed.getHeader().getAlgorithm())
                    || !signed.verify(new MACVerifier(Base64.getDecoder().decode(secretKey)))) {
                throw new IllegalArgumentException("Invalid token signature");
            }
            return signed.getJWTClaimsSet();
        } catch (ParseException | JOSEException ex) {
            throw new IllegalArgumentException("Invalid signed token", ex);
        }
    }

    public JWTClaimsSet parseSigned(String token) {
        JWTClaimsSet claims = verified(token);
        Date now = new Date();
        if (claims.getExpirationTime() == null || !claims.getExpirationTime().after(now)
                || (claims.getNotBeforeTime() != null && claims.getNotBeforeTime().after(now))) {
            throw new IllegalArgumentException("Token outside validity period");
        }
        return claims;
    }

    public String revokeKey(String token) {
        String jti = verified(token).getJWTID();
        return jti == null || jti.isEmpty() ? "sha:" + sha256(token) : "jti:" + jti;
    }

    public Date expirationOf(String token) {
        return verified(token).getExpirationTime();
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
            return parseSigned(token).getIntegerClaim("departmentId");
        } catch (Exception e) {
            return null;
        }
    }

    public String extractUsername(String token) {
        try {
            return parseSigned(token).getSubject();
        }catch (Exception e){
            return null;
        }
    }

    public boolean validateToken(String token, UserDetails userDetails) {
        final String username = extractUsername(token);
        return username != null && username.equals(userDetails.getUsername());
    }

    public String generateToken(String username) {
        return generateToken(username, false);
    }

    public String generateToken(String username, boolean remember) {
        return generateToken(username, remember, java.util.Set.of());
    }

    public String generateToken(String username, boolean remember, java.util.Set<String> editorApps) {
        long ttl = remember ? rememberTtlMillis : sessionTtlMillis;
        Date now = new Date();
        var builder = new JWTClaimsSet.Builder().subject(username).jwtID(UUID.randomUUID().toString())
                .issueTime(now).expirationTime(new Date(now.getTime() + ttl));
        if (!editorApps.isEmpty()) builder.claim("editorApps", java.util.List.copyOf(editorApps));
        return sign(builder.build());
    }

    public String sign(JWTClaimsSet claims) {
        SignedJWT signed = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            signed.sign(new MACSigner(Base64.getDecoder().decode(secretKey)));
            return signed.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException("Unable to sign access token", ex);
        }
    }

    //随机生成6位字符
    public static String randomString() {
        return RandomUtil.randomString(6);
    }
}

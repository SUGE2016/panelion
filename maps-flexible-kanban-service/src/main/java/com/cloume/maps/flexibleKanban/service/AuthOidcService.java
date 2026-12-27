package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.config.KanbanAuthSsoProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import jakarta.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authorization Code + PKCE against a standard OIDC issuer (Discovery).
 */
@Service
public class AuthOidcService {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Resource
    private KanbanAuthSsoProperties ssoProperties;
    @Resource
    private RestTemplate restTemplate;

    private final ConcurrentHashMap<String, Map<String, Object>> discoveryCache = new ConcurrentHashMap<String, Map<String, Object>>();

    public String authorizationUrl(String state, String verifier) {
        String endpoint = endpoint(publicIssuer(), "authorization_endpoint");
        return UriComponentsBuilder.fromUriString(endpoint)
                .queryParam("response_type", "code")
                .queryParam("client_id", ssoProperties.getClientId())
                .queryParam("redirect_uri", ssoProperties.getRedirectUri())
                .queryParam("scope", ssoProperties.getScopes())
                .queryParam("state", state)
                .queryParam("code_challenge", challenge(verifier))
                .queryParam("code_challenge_method", "S256")
                .encode()
                .toUriString();
    }

    public Map<?, ?> exchangeCode(String code, String verifier) {
        String endpoint = endpoint(internalIssuer(), "token_endpoint");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", ssoProperties.getRedirectUri());
        form.add("code_verifier", verifier);
        String id = ssoProperties.getClientId();
        String secret = ssoProperties.getClientSecret();
        String method = ssoProperties.getClientAuthMethod();
        if ("auto".equals(method)) {
            Object supported = discoveryCache.get(internalIssuer()).get("token_endpoint_auth_methods_supported");
            if (!StringUtils.hasText(secret)) method = "none";
            else if (supported instanceof java.util.List<?> methods
                    && methods.contains("client_secret_post") && !methods.contains("client_secret_basic")) {
                method = "client_secret_post";
            } else method = "client_secret_basic";
        }
        if (!"none".equals(method) && !StringUtils.hasText(secret)) {
            throw new IllegalStateException("Missing OIDC client secret");
        }
        switch (method) {
            case "client_secret_basic" -> headers.setBasicAuth(
                    java.net.URLEncoder.encode(id, java.nio.charset.StandardCharsets.UTF_8),
                    java.net.URLEncoder.encode(secret, java.nio.charset.StandardCharsets.UTF_8));
            case "client_secret_post" -> {
                form.add("client_id", id);
                form.add("client_secret", secret);
            }
            case "none" -> form.add("client_id", id);
            default -> throw new IllegalStateException("Unsupported OIDC client authentication method");
        }
        return restTemplate.postForEntity(
                endpoint,
                new HttpEntity<MultiValueMap<String, String>>(form, headers),
                Map.class).getBody();
    }

    public Map<?, ?> userInfo(String accessToken) {
        String endpoint = endpoint(internalIssuer(), "userinfo_endpoint");
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        return restTemplate.exchange(
                endpoint,
                HttpMethod.GET,
                new HttpEntity<Void>(headers),
                Map.class).getBody();
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> claimsFromIdToken(Object idToken) {
        if (idToken == null || !StringUtils.hasText(String.valueOf(idToken))) {
            return Collections.emptyMap();
        }
        String[] parts = String.valueOf(idToken).split("\\.");
        if (parts.length < 2) {
            return Collections.emptyMap();
        }
        try {
            byte[] json = Base64.getUrlDecoder().decode(parts[1]);
            return new ObjectMapper().readValue(json, Map.class);
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    public String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String challenge(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("PKCE SHA-256 unavailable", e);
        }
    }

    public String usernameFrom(Map<?, ?> info) {
        return firstText(info, "preferred_username", "username", "email", "sub");
    }

    public static String firstText(Map<?, ?> info, String... keys) {
        if (info == null) {
            return null;
        }
        for (String key : keys) {
            Object value = info.get(key);
            if (value != null && StringUtils.hasText(String.valueOf(value))) {
                return String.valueOf(value);
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private String endpoint(String issuer, String key) {
        Map<String, Object> doc = discoveryCache.get(issuer);
        if (doc == null) {
            String url = issuer + "/.well-known/openid-configuration";
            Map<?, ?> raw = restTemplate.getForObject(url, Map.class);
            if (raw == null) {
                throw new IllegalStateException("OIDC discovery empty: " + url);
            }
            doc = (Map<String, Object>) raw;
            discoveryCache.put(issuer, doc);
        }
        Object value = doc.get(key);
        if (value == null || !StringUtils.hasText(String.valueOf(value))) {
            throw new IllegalStateException("OIDC discovery missing " + key);
        }
        return String.valueOf(value);
    }

    private String publicIssuer() {
        String pub = ssoProperties.getPublicIssuerUri();
        if (StringUtils.hasText(pub)) {
            return pub.replaceAll("/+$", "");
        }
        return internalIssuer();
    }

    private String internalIssuer() {
        String issuer = ssoProperties.getIssuerUri();
        return issuer == null ? "" : issuer.replaceAll("/+$", "");
    }
}

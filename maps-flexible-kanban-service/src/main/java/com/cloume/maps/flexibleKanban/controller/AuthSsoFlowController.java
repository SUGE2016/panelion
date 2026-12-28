package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.config.KanbanAuthSsoProperties;
import com.cloume.maps.flexibleKanban.model.UserInfo;
import com.cloume.maps.flexibleKanban.model.vo.AuthInfoVO;
import com.cloume.maps.flexibleKanban.service.AuthOidcService;
import com.cloume.maps.flexibleKanban.service.AuthPkceStore;
import com.cloume.maps.flexibleKanban.service.AuthTokenService;
import com.cloume.maps.flexibleKanban.service.IUserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.client.HttpStatusCodeException;

import jakarta.annotation.Resource;
import com.cloume.maps.flexibleKanban.security.ApiAudit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Browser SSO: redirect to a standard OIDC IdP (Code + PKCE), then issue a kanban JWT.
 */
@Controller
@RequestMapping("/auth/sso")
public class AuthSsoFlowController {

    @Resource
    private KanbanAuthSsoProperties ssoProperties;
    @Resource
    private AuthOidcService authOidcService;
    @Resource
    private com.cloume.maps.flexibleKanban.security.EditorDelegation editor;
    @Resource
    private AuthPkceStore authPkceStore;
    @Resource
    private AuthTokenService authTokenService;
    @Resource
    private IUserService userService;
    @Resource
    private PasswordEncoder passwordEncoder;

    /** UI probe. No secrets. Same shape as MAPS GET /api/auth/sso. */
    @GetMapping
    @ResponseBody
    public RestResponse<?> mode() {
        boolean on = ssoProperties.isEnabled() && StringUtils.hasText(ssoProperties.getIssuerUri());
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("enabled", on);
        if (on && StringUtils.hasText(ssoProperties.getProviderName())) {
            body.put("providerName", ssoProperties.getProviderName().trim());
        }
        body.put("disableLocalLogin", ssoProperties.isDisableLocalLogin());
        String issuer = ssoProperties.getIssuerUri();
        body.put("issuerUri", issuer == null ? "" : issuer);
        body.put("clientId", ssoProperties.getClientId() == null ? "" : ssoProperties.getClientId());
        body.put("mode", on ? "oidc" : "local");
        body.put("loginStyle", on ? "redirect" : "form");
        body.put("authorizePath", "/flexible-kanban/auth/sso/authorize");
        body.put("loginPath", "/flexible-kanban/auth/login");
        return RestResponse.good(body);
    }

    @GetMapping("/authorize")
    public void authorize(@RequestParam(value = "return", required = false) String returnTo,
                          @RequestParam(value = "remember", required = false) String remember,
                          HttpServletRequest request,
                          HttpServletResponse response) throws IOException {
        if (!ssoProperties.isEnabled() || !StringUtils.hasText(ssoProperties.getIssuerUri())) {
            response.sendError(400, "SSO is not enabled");
            return;
        }
        String state = authOidcService.randomToken();
        String verifier = authOidcService.randomToken();
        authPkceStore.put(state, verifier, safeFrontReturn(returnTo, request), "1".equals(remember));
        response.sendRedirect(authOidcService.authorizationUrl(state, verifier));
    }

    @GetMapping("/callback")
    @ResponseBody
    public RestResponse<?> callback(@RequestParam(value = "code", required = false) String code,
                                    @RequestParam(value = "state", required = false) String state,
                                    @RequestParam(value = "error", required = false) String error,
                                    HttpServletRequest request,
                                    HttpServletResponse response) throws IOException {
        if (StringUtils.hasText(error)) {
            return RestResponse.bad(-1, "IdP error: " + error);
        }
        if (!StringUtils.hasText(code) || !StringUtils.hasText(state)) {
            return RestResponse.bad(-1, "missing code/state");
        }
        AuthPkceStore.Ticket ticket = authPkceStore.takeTicket(state);
        if (ticket == null) {
            return RestResponse.bad(-1, "invalid state");
        }
        String verifier = ticket.verifier;
        Map<?, ?> token;
        try {
            token = authOidcService.exchangeCode(code, verifier);
        } catch (HttpStatusCodeException ex) {
            return RestResponse.bad(ex.getStatusCode().value(), "token: " + ex.getStatusText());
        }
        if (token == null || token.get("access_token") == null) {
            return RestResponse.bad(-1, "token exchange empty");
        }
        Map<?, ?> info;
        java.util.Set<String> editorApps = java.util.Set.of();
        try {
            info = authOidcService.userInfo(String.valueOf(token.get("access_token")));
            editorApps = editor.allowedApps(info);
        } catch (HttpStatusCodeException ex) {
            info = authOidcService.claimsFromIdToken(token.get("id_token"));
        }
        if (info == null || info.isEmpty()) {
            info = authOidcService.claimsFromIdToken(token.get("id_token"));
        }
        String username = authOidcService.usernameFrom(info);
        if (!StringUtils.hasText(username)) {
            return RestResponse.bad(-1, "userinfo has no username");
        }
        UserInfo user = userService.findByUserName(username);
        if (user == null) {
            if (!ssoProperties.isJitProvision()) {
                return RestResponse.bad(-1, "IdP user not bound: " + username);
            }
            user = new UserInfo();
            user.setUserName(username);
            user.setRealName(AuthOidcService.firstText(info, "name", "preferred_username", "email"));
            if (!StringUtils.hasText(user.getRealName())) {
                user.setRealName(username);
            }
            user.setPassWord(passwordEncoder.encode(UUID.randomUUID().toString()));
            user = userService.save(user);
        }
        AuthInfoVO issued = authTokenService.issue(user, ticket.remember, editorApps);
        ApiAudit.actor(request, user.getId());
        String dest = frontRedirect(issued, ticket.returnTo);
        if (StringUtils.hasText(dest)) {
            response.sendRedirect(dest);
            return null;
        }
        return RestResponse.good(issued);
    }

    private String frontRedirect(AuthInfoVO issued, String returnTo) {
        String dest = StringUtils.hasText(returnTo) ? returnTo : ssoProperties.getPostLoginRedirect();
        if (!StringUtils.hasText(dest)) {
            return null;
        }
        String query = "sso_token=" + enc(issued.getAccess_token())
                + "&user_id=" + enc(issued.getUser_id())
                + "&username=" + enc(issued.getUsername());
        int hash = dest.indexOf('#');
        if (hash >= 0) {
            String afterHash = dest.substring(hash);
            String join = afterHash.contains("?") ? "&" : "?";
            return dest + join + query;
        }
        return dest + (dest.contains("?") ? "&" : "?") + query;
    }

    /** Viewer / Manager 登录页。只收本机或与默认回跳同 host，避免开放重定向。 */
    private String safeFrontReturn(String dest, HttpServletRequest request) {
        if (!StringUtils.hasText(dest)) {
            return "";
        }
        try {
            URI uri = URI.create(dest.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                return "";
            }
            if ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host)) {
                return dest.trim();
            }
            if (request != null && host.equalsIgnoreCase(request.getServerName())) {
                return dest.trim();
            }
            String fallback = ssoProperties.getPostLoginRedirect();
            if (StringUtils.hasText(fallback)) {
                URI def = URI.create(fallback);
                if (def.getHost() != null && def.getHost().equalsIgnoreCase(host)) {
                    return dest.trim();
                }
            }
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }

    private static String enc(String value) {
        if (value == null) {
            return "";
        }
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }
}

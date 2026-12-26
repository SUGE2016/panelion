package com.cloume.maps.flexibleKanban.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Optional standard OIDC. Off = local accounts only.
 * Any IdP that publishes {@code /.well-known/openid-configuration}.
 */
@Data
@Component
@ConfigurationProperties(prefix = "kanban.auth.sso")
public class KanbanAuthSsoProperties {

    private boolean enabled = false;
    private String providerName = "";

    /** When true and SSO is on, POST /auth/login is rejected. */
    private boolean disableLocalLogin = false;

    /** OIDC issuer, e.g. https://idp.example.com/realms/kanban */
    private String issuerUri = "";

    /**
     * Browser-facing issuer for the authorize redirect.
     * Empty = issuerUri. Use when service talks to IdP on an internal host.
     */
    private String publicIssuerUri = "";

    private String clientId = "kanban";

    /** Optional confidential-client secret. Public + PKCE can leave this empty. */
    private String clientSecret = "";

    private String clientAuthMethod = "auto";

    /** Must be registered at the IdP. Default goes through manager's vue proxy. */
    private String redirectUri = "http://127.0.0.1:9081/flexible-kanban/auth/sso/callback";

    /** SPA URL after callback; token is appended as hash query. */
    private String postLoginRedirect = "http://127.0.0.1:9081/#/login";

    private String scopes = "openid profile";

    /** Create a local user on first IdP login. */
    private boolean jitProvision = true;
}

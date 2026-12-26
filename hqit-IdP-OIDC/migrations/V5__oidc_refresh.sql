CREATE TABLE identity_oidc_refresh (
    digest varchar(64) PRIMARY KEY,
    account_id varchar(36) NOT NULL REFERENCES identity_account(id),
    client_id varchar(120) NOT NULL, sid text NOT NULL,
    scope varchar(120) NOT NULL, expires_at bigint NOT NULL
);
CREATE INDEX identity_oidc_refresh_expiry ON identity_oidc_refresh(expires_at);

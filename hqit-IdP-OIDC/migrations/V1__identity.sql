CREATE TABLE identity_account (
    id varchar(36) PRIMARY KEY, username varchar(120) UNIQUE NOT NULL,
    password_hash text NOT NULL, enabled boolean NOT NULL DEFAULT true
);
CREATE TABLE identity_session (
    digest varchar(64) PRIMARY KEY, account_id varchar(36) NOT NULL REFERENCES identity_account(id),
    expires_at bigint NOT NULL
);
CREATE TABLE identity_code (
    digest varchar(64) PRIMARY KEY, account_id varchar(36) NOT NULL REFERENCES identity_account(id),
    client_id varchar(120) NOT NULL, redirect_uri text NOT NULL, challenge varchar(128) NOT NULL,
    nonce text NOT NULL, scope varchar(120) NOT NULL, expires_at bigint NOT NULL
);
CREATE TABLE identity_token (
    digest varchar(64) PRIMARY KEY, account_id varchar(36) NOT NULL REFERENCES identity_account(id),
    client_id varchar(120) NOT NULL, expires_at bigint NOT NULL
);
CREATE TABLE identity_attempt (
    digest varchar(64) PRIMARY KEY, count integer NOT NULL, window_start bigint NOT NULL
);
CREATE INDEX identity_session_expiry ON identity_session(expires_at);
CREATE INDEX identity_code_expiry ON identity_code(expires_at);
CREATE INDEX identity_token_expiry ON identity_token(expires_at);

CREATE TABLE identity_oauth_client (
 id varchar(100) PRIMARY KEY, name varchar(120) NOT NULL, redirect_uris jsonb NOT NULL,
 created_at bigint NOT NULL, registration_source varchar(64) NOT NULL
);
CREATE TABLE identity_oauth_request (
 digest varchar(64) PRIMARY KEY, parameters jsonb NOT NULL, expires_at bigint NOT NULL
);
CREATE TABLE identity_oauth_code (
 digest varchar(64) PRIMARY KEY, account_id varchar(100) NOT NULL, sid varchar(100) NOT NULL,
 client_id varchar(100) NOT NULL REFERENCES identity_oauth_client(id), redirect_uri text NOT NULL,
 challenge varchar(128) NOT NULL, resource text NOT NULL, scope text NOT NULL, expires_at bigint NOT NULL
);
CREATE TABLE identity_oauth_grant (
 id varchar(100) PRIMARY KEY, account_id varchar(100) NOT NULL, sid varchar(100) NOT NULL,
 client_id varchar(100) NOT NULL REFERENCES identity_oauth_client(id), resource text NOT NULL,
 scope text NOT NULL, expires_at bigint NOT NULL, revoked boolean NOT NULL DEFAULT false
);
CREATE TABLE identity_oauth_token (
 digest varchar(64) PRIMARY KEY, grant_id varchar(100) NOT NULL REFERENCES identity_oauth_grant(id) ON DELETE CASCADE,
 kind varchar(10) NOT NULL CHECK(kind IN ('access','refresh')), expires_at bigint NOT NULL, used boolean NOT NULL DEFAULT false
);
CREATE INDEX identity_oauth_token_grant ON identity_oauth_token(grant_id);
CREATE INDEX identity_oauth_grant_sid ON identity_oauth_grant(sid);

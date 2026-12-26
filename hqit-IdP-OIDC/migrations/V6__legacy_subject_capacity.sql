-- Preserve legacy Panelion subjects (usernames) when explicitly importing accounts.
ALTER TABLE identity_account ALTER COLUMN id TYPE varchar(160);
ALTER TABLE identity_session ALTER COLUMN account_id TYPE varchar(160);
ALTER TABLE identity_code ALTER COLUMN account_id TYPE varchar(160);
ALTER TABLE identity_token ALTER COLUMN account_id TYPE varchar(160);
ALTER TABLE identity_oidc_refresh ALTER COLUMN account_id TYPE varchar(160);
ALTER TABLE identity_oauth_code ALTER COLUMN account_id TYPE varchar(160);
ALTER TABLE identity_oauth_grant ALTER COLUMN account_id TYPE varchar(160);

ALTER TABLE identity_session ADD COLUMN sid varchar(64);
UPDATE identity_session SET sid = digest;
ALTER TABLE identity_session ALTER COLUMN sid SET NOT NULL;
CREATE UNIQUE INDEX identity_session_sid ON identity_session(sid);
ALTER TABLE identity_code ADD COLUMN sid varchar(64);
ALTER TABLE identity_token ADD COLUMN sid varchar(64);
CREATE INDEX identity_code_sid ON identity_code(sid);
CREATE INDEX identity_token_sid ON identity_token(sid);

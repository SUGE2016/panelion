ALTER TABLE identity_account ADD COLUMN display_name VARCHAR(160);
ALTER TABLE identity_account ADD COLUMN version INTEGER NOT NULL DEFAULT 1;
CREATE TABLE identity_group (id VARCHAR(160) PRIMARY KEY, display_name VARCHAR(160) NOT NULL, version INTEGER NOT NULL DEFAULT 1);
CREATE TABLE identity_group_member (group_id VARCHAR(160) NOT NULL REFERENCES identity_group(id), account_id VARCHAR(160) NOT NULL REFERENCES identity_account(id), PRIMARY KEY(group_id,account_id));

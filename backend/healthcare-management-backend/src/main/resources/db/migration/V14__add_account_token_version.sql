ALTER TABLE user_accounts
    ADD COLUMN token_version BIGINT NOT NULL DEFAULT 0;

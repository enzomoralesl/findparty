-- Busca por trecho de texto com índice (usuários, locais e festas).
CREATE EXTENSION IF NOT EXISTS pg_trgm;

ALTER TABLE users
    ADD COLUMN birth_date            DATE,
    ADD COLUMN terms_accepted_at     TIMESTAMPTZ,
    ADD COLUMN terms_version         VARCHAR(20),
    ADD COLUMN email_verified_at     TIMESTAMPTZ,
    ADD COLUMN username_changed_at   TIMESTAMPTZ,
    ADD COLUMN failed_login_count    INT         NOT NULL DEFAULT 0,
    ADD COLUMN locked_until          TIMESTAMPTZ,
    ADD COLUMN attendance_visibility VARCHAR(20) NOT NULL DEFAULT 'FOLLOWERS'
        CONSTRAINT ck_users_attendance_visibility
            CHECK (attendance_visibility IN ('EVERYONE', 'FOLLOWERS', 'NOBODY'));

CREATE INDEX ix_users_username_trgm ON users USING GIN (lower(username) gin_trgm_ops);
CREATE INDEX ix_users_name_trgm ON users USING GIN (lower(name) gin_trgm_ops);

-- Tokens de uso único enviados por e-mail (só o hash é guardado).
CREATE TABLE user_tokens (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    type       VARCHAR(30) NOT NULL CHECK (type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET', 'EMAIL_CHANGE')),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    payload    VARCHAR(254),
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_user_tokens_user_type ON user_tokens (user_id, type);
CREATE INDEX ix_user_tokens_expires ON user_tokens (expires_at);

CREATE TABLE user_blocks (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    blocker_id BIGINT      NOT NULL REFERENCES users (id),
    blocked_id BIGINT      NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_user_blocks UNIQUE (blocker_id, blocked_id),
    CONSTRAINT ck_user_blocks_not_self CHECK (blocker_id <> blocked_id)
);
CREATE INDEX ix_user_blocks_blocked ON user_blocks (blocked_id);

CREATE TABLE reports (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reporter_id      BIGINT       NOT NULL REFERENCES users (id),
    target_type      VARCHAR(10)  NOT NULL CHECK (target_type IN ('PARTY', 'COMMENT', 'POST')),
    target_public_id UUID         NOT NULL,
    target_owner_id  BIGINT REFERENCES users (id),
    reason           VARCHAR(20)  NOT NULL CHECK (reason IN ('SPAM', 'OFFENSIVE', 'HARASSMENT', 'FALSE_INFO',
                                                             'INAPPROPRIATE', 'SCAM', 'OTHER')),
    details          VARCHAR(1000),
    status           VARCHAR(10)  NOT NULL CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED')),
    resolved_by      BIGINT REFERENCES users (id),
    resolved_at      TIMESTAMPTZ,
    resolution_note  VARCHAR(500),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version          BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ux_reports_once UNIQUE (reporter_id, target_type, target_public_id)
);
CREATE INDEX ix_reports_status_created ON reports (status, created_at);
CREATE INDEX ix_reports_target_open ON reports (target_type, target_public_id) WHERE status = 'OPEN';

-- conteúdo ocultado automaticamente por excesso de denúncias (pode ser restaurado pelo ADMIN)
ALTER TABLE comments ADD COLUMN hidden_by_reports BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE posts ADD COLUMN hidden_by_reports BOOLEAN NOT NULL DEFAULT FALSE;

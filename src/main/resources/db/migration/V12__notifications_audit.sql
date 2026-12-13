CREATE TABLE notifications (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient_id     BIGINT      NOT NULL REFERENCES users (id),
    type             VARCHAR(40) NOT NULL,
    actor_id         BIGINT REFERENCES users (id),
    party_id         BIGINT REFERENCES parties (id) ON DELETE CASCADE,
    target_public_id UUID,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at          TIMESTAMPTZ
);
CREATE INDEX ix_notifications_recipient ON notifications (recipient_id, created_at DESC, id DESC);
CREATE INDEX ix_notifications_unread ON notifications (recipient_id) WHERE read_at IS NULL;
CREATE INDEX ix_notifications_created ON notifications (created_at);

-- Trilha de auditoria da moderação: quem fez o quê, em qual alvo.
CREATE TABLE moderation_actions (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id    BIGINT      NOT NULL REFERENCES users (id),
    action      VARCHAR(40) NOT NULL,
    target_type VARCHAR(20) NOT NULL,
    target_id   VARCHAR(64) NOT NULL,
    details     VARCHAR(1000),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_moderation_actions_created ON moderation_actions (created_at DESC);
CREATE INDEX ix_moderation_actions_target ON moderation_actions (target_type, target_id);

-- Orçamento diário de chamadas a provedores externos, compartilhado entre instâncias e reinícios.
CREATE TABLE provider_daily_usage (
    provider   VARCHAR(40) NOT NULL,
    usage_date DATE        NOT NULL,
    calls      INT         NOT NULL,
    PRIMARY KEY (provider, usage_date)
);

-- Avaliações também podem ser denunciadas.
DO
$$
    DECLARE
        c record;
    BEGIN
        FOR c IN SELECT conname
                 FROM pg_constraint
                 WHERE conrelid = 'reports'::regclass
                   AND contype = 'c'
                   AND pg_get_constraintdef(oid) LIKE '%target_type%'
            LOOP
                EXECUTE format('ALTER TABLE reports DROP CONSTRAINT %I', c.conname);
            END LOOP;
    END
$$;
ALTER TABLE reports
    ADD CONSTRAINT ck_reports_target_type CHECK (target_type IN ('PARTY', 'COMMENT', 'POST', 'RATING'));

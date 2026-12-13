-- Contas privadas: seguir uma conta privada vira um pedido que o dono aceita ou recusa.
ALTER TABLE users ADD COLUMN private_account BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE follow_requests (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    requester_id BIGINT      NOT NULL REFERENCES users (id),
    target_id    BIGINT      NOT NULL REFERENCES users (id),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_follow_requests UNIQUE (requester_id, target_id),
    CONSTRAINT ck_follow_requests_not_self CHECK (requester_id <> target_id)
);
CREATE INDEX ix_follow_requests_target ON follow_requests (target_id, created_at);

-- Festa de organizador banido fica SUSPENSA (reversível); suspended_from guarda o status para a volta.
ALTER TABLE parties DROP CONSTRAINT ck_parties_status;
ALTER TABLE parties
    ADD CONSTRAINT ck_parties_status
        CHECK (status IN ('RASCUNHO', 'PUBLICADA', 'ADIADA', 'SUSPENSA', 'CANCELADA', 'ENCERRADA', 'REMOVIDA')),
    ADD COLUMN suspended_from VARCHAR(20);

-- Solicitações e reivindicações pendentes de uma conta excluída são canceladas. Os CHECKs originais são
-- localizados pela definição, para não depender do nome gerado automaticamente.
DO
$$
    DECLARE
        c record;
    BEGIN
        FOR c IN SELECT conrelid::regclass AS tbl, conname
                 FROM pg_constraint
                 WHERE conrelid IN ('organizer_requests'::regclass, 'party_claims'::regclass)
                   AND contype = 'c'
                   AND pg_get_constraintdef(oid) LIKE '%PENDING%'
            LOOP
                EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', c.tbl, c.conname);
            END LOOP;
    END
$$;
ALTER TABLE organizer_requests
    ADD CONSTRAINT ck_organizer_requests_status
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'));
ALTER TABLE party_claims
    ADD CONSTRAINT ck_party_claims_status
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'));

-- Notificação de festa removida guarda o título e a data (a festa deixa de poder ser aberta).
ALTER TABLE notifications
    ADD COLUMN snapshot_title     VARCHAR(150),
    ADD COLUMN snapshot_starts_at TIMESTAMPTZ;

-- Resposta do organizador a uma avaliação que foi editada depois.
ALTER TABLE ratings ADD COLUMN reply_outdated BOOLEAN NOT NULL DEFAULT FALSE;

-- Lembrete: a chave passa a ser (usuário, festa, data de início). Guardar a data para a qual o lembrete
-- saiu faz uma festa remarcada gerar um lembrete novo.
ALTER TABLE attendances ADD COLUMN reminded_for TIMESTAMPTZ;
UPDATE attendances a
SET reminded_for = p.starts_at
FROM parties p
WHERE p.id = a.party_id
  AND a.reminded_at IS NOT NULL;
ALTER TABLE attendances DROP COLUMN reminded_at;

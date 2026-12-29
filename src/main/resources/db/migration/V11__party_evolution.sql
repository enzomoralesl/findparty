-- O motivo passa a valer para cancelamento, adiamento e remoção pela moderação.
ALTER TABLE parties RENAME COLUMN cancel_reason TO status_reason;

ALTER TABLE parties
    ADD COLUMN price_type  VARCHAR(10),
    ADD COLUMN venue_id    BIGINT REFERENCES venues (id),
    ADD COLUMN series_id   UUID,
    ADD COLUMN search_text TEXT NOT NULL DEFAULT '';

-- Preço: "gratuita" deixa de ser confundida com "preço não informado".
UPDATE parties
SET price_type = CASE
                     WHEN price_max = 0 THEN 'FREE'
                     WHEN price_min IS NOT NULL OR price_max IS NOT NULL THEN 'PAID'
                     WHEN origin = 'IMPORTADA' THEN 'UNKNOWN'
                     ELSE 'FREE'
    END;
UPDATE parties SET price_min = NULL, price_max = NULL WHERE price_type <> 'PAID';
ALTER TABLE parties ALTER COLUMN price_type SET NOT NULL;
ALTER TABLE parties
    ADD CONSTRAINT ck_parties_price_type CHECK (price_type IN ('FREE', 'PAID', 'UNKNOWN')),
    ADD CONSTRAINT ck_parties_price_values CHECK (
        (price_type = 'PAID' AND (price_min IS NOT NULL OR price_max IS NOT NULL))
            OR (price_type <> 'PAID' AND price_min IS NULL AND price_max IS NULL));

-- Novos valores de classificação etária e de status. Os CHECKs originais são localizados pela definição,
-- para não depender do nome gerado automaticamente.
DO
$$
    DECLARE
        c record;
    BEGIN
        FOR c IN SELECT conname
                 FROM pg_constraint
                 WHERE conrelid = 'parties'::regclass
                   AND contype = 'c'
                   AND (pg_get_constraintdef(oid) LIKE '%age_rating%'
                     OR pg_get_constraintdef(oid) LIKE '%RASCUNHO%')
            LOOP
                EXECUTE format('ALTER TABLE parties DROP CONSTRAINT %I', c.conname);
            END LOOP;
    END
$$;
-- 'NAO_INFORMADA' tem 13 caracteres e não cabe no VARCHAR(10) da V2.
ALTER TABLE parties ALTER COLUMN age_rating TYPE VARCHAR(20);
ALTER TABLE parties
    ADD CONSTRAINT ck_parties_age_rating
        CHECK (age_rating IN ('LIVRE', 'CATORZE', 'DEZESSEIS', 'DEZOITO', 'NAO_INFORMADA')),
    ADD CONSTRAINT ck_parties_status
        CHECK (status IN ('RASCUNHO', 'PUBLICADA', 'ADIADA', 'CANCELADA', 'ENCERRADA', 'REMOVIDA'));

-- Festas importadas sem restrição informada estavam gravadas como LIVRE.
UPDATE parties SET age_rating = 'NAO_INFORMADA' WHERE origin = 'IMPORTADA' AND age_rating = 'LIVRE';

-- Texto de busca normalizado (minúsculas, sem acento), mantido pela aplicação.
UPDATE parties SET search_text = lower(title || ' ' || venue_name || ' ' || coalesce(description, ''));
CREATE INDEX ix_parties_search_trgm ON parties USING GIN (search_text gin_trgm_ops);

-- Busca pela área visível do mapa (bounding box) usa a geometria; a busca por raio usa a geografia.
CREATE INDEX ix_parties_location ON parties USING GIST (location);
CREATE INDEX ix_parties_venue ON parties (venue_id, starts_at) WHERE venue_id IS NOT NULL;
CREATE INDEX ix_parties_series ON parties (series_id, starts_at) WHERE series_id IS NOT NULL;

CREATE TABLE party_lineup (
    party_id    BIGINT       NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    position    INT          NOT NULL,
    artist_name VARCHAR(100) NOT NULL,
    PRIMARY KEY (party_id, position)
);

-- Organizador reivindica uma festa importada.
CREATE TABLE party_claims (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    party_id      BIGINT        NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    user_id       BIGINT        NOT NULL REFERENCES users (id),
    message       VARCHAR(1000) NOT NULL,
    status        VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    decided_by    BIGINT REFERENCES users (id),
    decided_at    TIMESTAMPTZ,
    decision_note VARCHAR(500),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version       BIGINT        NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_party_claims_pending ON party_claims (party_id, user_id) WHERE status = 'PENDING';
CREATE INDEX ix_party_claims_status ON party_claims (status, created_at);

-- Avaliações ganham id público (deixam de expor o id sequencial) e a resposta do organizador.
ALTER TABLE ratings
    ADD COLUMN public_id  UUID NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN reply_text VARCHAR(1000),
    ADD COLUMN replied_at TIMESTAMPTZ;
CREATE UNIQUE INDEX ux_ratings_public_id ON ratings (public_id);

-- Controle do lembrete enviado a quem marcou "vou".
ALTER TABLE attendances ADD COLUMN reminded_at TIMESTAMPTZ;

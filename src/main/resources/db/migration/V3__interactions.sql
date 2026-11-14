CREATE TABLE party_likes (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    party_id   BIGINT      NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_party_likes UNIQUE (user_id, party_id)
);
CREATE INDEX ix_party_likes_party ON party_likes (party_id, created_at);

CREATE TABLE favorites (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    party_id   BIGINT      NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_favorites UNIQUE (user_id, party_id)
);
CREATE INDEX ix_favorites_party ON favorites (party_id, created_at);

CREATE TABLE attendances (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id),
    party_id    BIGINT      NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    status      VARCHAR(10) NOT NULL CHECK (status IN ('GOING', 'ATTENDED')),
    going_at    TIMESTAMPTZ,
    attended_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version     BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT ux_attendances UNIQUE (user_id, party_id)
);
CREATE INDEX ix_attendances_party_status ON attendances (party_id, status);

CREATE TABLE ratings (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    party_id   BIGINT      NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    score      SMALLINT    NOT NULL CHECK (score BETWEEN 1 AND 5),
    text       VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version    BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT ux_ratings UNIQUE (user_id, party_id)
);
CREATE INDEX ix_ratings_party ON ratings (party_id, created_at DESC);
CREATE INDEX ix_ratings_user ON ratings (user_id, created_at DESC);

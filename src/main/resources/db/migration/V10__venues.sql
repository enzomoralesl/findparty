-- Local (casa noturna, espaço de eventos) como entidade própria, com página e seguidores.
CREATE TABLE venues (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id       UUID         NOT NULL UNIQUE,
    name            VARCHAR(150) NOT NULL,
    address         VARCHAR(300),
    city            VARCHAR(100) NOT NULL,
    city_normalized VARCHAR(100) NOT NULL,
    location        geometry(Point, 4326) NOT NULL,
    description     VARCHAR(2000),
    image_key       VARCHAR(300),
    created_by      BIGINT REFERENCES users (id),
    provider        VARCHAR(40),
    external_id     VARCHAR(100),
    follower_count  INT          NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version         BIGINT       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_venues_provider_external ON venues (provider, external_id) WHERE external_id IS NOT NULL;
CREATE INDEX ix_venues_city_name ON venues (city_normalized, name);
CREATE INDEX ix_venues_name_trgm ON venues USING GIN (lower(name) gin_trgm_ops);

CREATE TABLE venue_follows (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    venue_id   BIGINT      NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_venue_follows UNIQUE (user_id, venue_id)
);
CREATE INDEX ix_venue_follows_venue ON venue_follows (venue_id);

CREATE TABLE genres (
    id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(60) NOT NULL
);

INSERT INTO genres (slug, name) VALUES
    ('eletronica', 'Eletrônica'), ('house', 'House'), ('techno', 'Techno'), ('funk', 'Funk'),
    ('sertanejo', 'Sertanejo'), ('pagode', 'Pagode'), ('samba', 'Samba'), ('rock', 'Rock'),
    ('pop', 'Pop'), ('hip-hop', 'Hip-Hop / Rap'), ('reggaeton', 'Reggaeton'), ('mpb', 'MPB'),
    ('forro', 'Forró'), ('axe', 'Axé'), ('indie', 'Indie'), ('jazz', 'Jazz / Blues'),
    ('latina', 'Música Latina'), ('reggae', 'Reggae'), ('metal', 'Metal'), ('outros', 'Outros');

CREATE TABLE parties (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id      UUID          NOT NULL UNIQUE,
    title          VARCHAR(150)  NOT NULL,
    description    TEXT,
    starts_at      TIMESTAMPTZ   NOT NULL,
    ends_at        TIMESTAMPTZ   NOT NULL,
    timezone       VARCHAR(50)   NOT NULL DEFAULT 'America/Sao_Paulo',
    venue_name     VARCHAR(150)  NOT NULL,
    address        VARCHAR(300),
    city           VARCHAR(100)  NOT NULL,
    city_normalized VARCHAR(100) NOT NULL,
    location       geometry(Point, 4326) NOT NULL,
    price_min      NUMERIC(10, 2),
    price_max      NUMERIC(10, 2),
    currency       VARCHAR(3)    NOT NULL DEFAULT 'BRL',
    age_rating     VARCHAR(10)   NOT NULL DEFAULT 'DEZOITO' CHECK (age_rating IN ('LIVRE', 'DEZESSEIS', 'DEZOITO', 'CATORZE')),
    ticket_url     VARCHAR(500),
    organizer_id   BIGINT REFERENCES users (id),
    status         VARCHAR(20)   NOT NULL CHECK (status IN ('RASCUNHO', 'PUBLICADA', 'CANCELADA', 'ENCERRADA')),
    cancel_reason  VARCHAR(300),
    origin         VARCHAR(20)   NOT NULL CHECK (origin IN ('MANUAL', 'IMPORTADA')),
    provider       VARCHAR(40),
    external_id    VARCHAR(100),
    external_url   VARCHAR(500),
    last_synced_at TIMESTAMPTZ,
    missed_syncs   INT           NOT NULL DEFAULT 0,
    sync_locked    BOOLEAN       NOT NULL DEFAULT FALSE,
    like_count     INT           NOT NULL DEFAULT 0,
    favorite_count INT           NOT NULL DEFAULT 0,
    going_count    INT           NOT NULL DEFAULT 0,
    rating_count   INT           NOT NULL DEFAULT 0,
    rating_sum     INT           NOT NULL DEFAULT 0,
    trending_score DOUBLE PRECISION NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version        BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_parties_dates CHECK (ends_at > starts_at),
    CONSTRAINT ck_parties_price CHECK (price_min IS NULL OR price_max IS NULL OR price_min <= price_max),
    CONSTRAINT ck_parties_import CHECK (origin = 'MANUAL' OR (provider IS NOT NULL AND external_id IS NOT NULL))
);

CREATE UNIQUE INDEX ux_parties_provider_external ON parties (provider, external_id) WHERE external_id IS NOT NULL;
-- busca por raio: ST_DWithin(location::geography, ...)
CREATE INDEX ix_parties_location_geog ON parties USING GIST ((location::geography));
CREATE INDEX ix_parties_city_starts ON parties (city_normalized, starts_at);
CREATE INDEX ix_parties_published_starts ON parties (starts_at) WHERE status = 'PUBLICADA';
CREATE INDEX ix_parties_published_ends ON parties (ends_at) WHERE status = 'PUBLICADA';
CREATE INDEX ix_parties_trending ON parties (trending_score DESC) WHERE status = 'PUBLICADA' AND trending_score > 0;
CREATE INDEX ix_parties_organizer ON parties (organizer_id);

CREATE TABLE party_genres (
    party_id BIGINT NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    genre_id BIGINT NOT NULL REFERENCES genres (id),
    PRIMARY KEY (party_id, genre_id)
);
CREATE INDEX ix_party_genres_genre ON party_genres (genre_id, party_id);

CREATE TABLE party_images (
    party_id  BIGINT       NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    position  INT          NOT NULL,
    image_ref VARCHAR(500) NOT NULL,
    PRIMARY KEY (party_id, position)
);

CREATE TABLE genre_mappings (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider      VARCHAR(40)  NOT NULL,
    external_name VARCHAR(100) NOT NULL,
    genre_id      BIGINT       NOT NULL REFERENCES genres (id),
    UNIQUE (provider, external_name)
);

INSERT INTO genre_mappings (provider, external_name, genre_id)
SELECT 'ticketmaster', m.ext, g.id
FROM (VALUES
    ('dance/electronic', 'eletronica'), ('electronic', 'eletronica'), ('house', 'house'), ('techno', 'techno'),
    ('hip-hop/rap', 'hip-hop'), ('rock', 'rock'), ('alternative', 'indie'), ('pop', 'pop'),
    ('latin', 'latina'), ('reggae', 'reggae'), ('metal', 'metal'), ('jazz', 'jazz'), ('blues', 'jazz'),
    ('country', 'sertanejo'), ('sertanejo', 'sertanejo'), ('samba', 'samba'), ('pagode', 'pagode'),
    ('funk', 'funk'), ('mpb', 'mpb'), ('forró', 'forro'), ('axé', 'axe'), ('world', 'outros'), ('other', 'outros')
) AS m(ext, slug)
JOIN genres g ON g.slug = m.slug;

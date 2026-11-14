CREATE TABLE posts (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id     UUID          NOT NULL UNIQUE,
    author_id     BIGINT        NOT NULL REFERENCES users (id),
    party_id      BIGINT        NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    text          VARCHAR(2000) NOT NULL,
    comment_count INT           NOT NULL DEFAULT 0,
    edited_at     TIMESTAMPTZ,
    deleted_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version       BIGINT        NOT NULL DEFAULT 0
);
CREATE INDEX ix_posts_party ON posts (party_id, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX ix_posts_author ON posts (author_id, created_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE post_images (
    post_id     BIGINT       NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    position    INT          NOT NULL,
    storage_key VARCHAR(300) NOT NULL,
    PRIMARY KEY (post_id, position)
);

CREATE TABLE comments (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id            UUID          NOT NULL UNIQUE,
    author_id            BIGINT        NOT NULL REFERENCES users (id),
    party_id             BIGINT REFERENCES parties (id) ON DELETE CASCADE,
    post_id              BIGINT REFERENCES posts (id) ON DELETE CASCADE,
    parent_id            BIGINT REFERENCES comments (id) ON DELETE CASCADE,
    text                 VARCHAR(1000) NOT NULL,
    reply_count          INT           NOT NULL DEFAULT 0,
    edited_at            TIMESTAMPTZ,
    deleted_at           TIMESTAMPTZ,
    deleted_by_moderator BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version              BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_comments_single_target CHECK ((party_id IS NULL) <> (post_id IS NULL))
);
CREATE INDEX ix_comments_party ON comments (party_id, parent_id, created_at) WHERE party_id IS NOT NULL;
CREATE INDEX ix_comments_post ON comments (post_id, parent_id, created_at) WHERE post_id IS NOT NULL;
CREATE INDEX ix_comments_parent ON comments (parent_id, created_at) WHERE parent_id IS NOT NULL;

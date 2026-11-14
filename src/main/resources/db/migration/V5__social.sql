CREATE TABLE follows (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    follower_id BIGINT      NOT NULL REFERENCES users (id),
    followee_id BIGINT      NOT NULL REFERENCES users (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_follows UNIQUE (follower_id, followee_id),
    CONSTRAINT ck_follows_not_self CHECK (follower_id <> followee_id)
);
CREATE INDEX ix_follows_followee ON follows (followee_id, created_at DESC);
CREATE INDEX ix_follows_follower ON follows (follower_id, created_at DESC);

CREATE TABLE activities (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id   BIGINT      NOT NULL REFERENCES users (id),
    type       VARCHAR(30) NOT NULL,
    party_id   BIGINT      NOT NULL REFERENCES parties (id) ON DELETE CASCADE,
    ref_id     BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_activities_actor_created ON activities (actor_id, created_at DESC, id DESC);
CREATE INDEX ix_activities_created ON activities (created_at);

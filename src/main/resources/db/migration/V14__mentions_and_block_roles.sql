-- Menções (@username) em comentários e posts. O texto continua guardado como foi escrito; esta tabela liga
-- cada menção ao usuário mencionado. handle = como a pessoa foi escrita no texto (sem @, em minúsculas).
CREATE TABLE mentions (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    comment_id        BIGINT REFERENCES comments (id) ON DELETE CASCADE,
    post_id           BIGINT REFERENCES posts (id) ON DELETE CASCADE,
    mentioned_user_id BIGINT      NOT NULL REFERENCES users (id),
    handle            VARCHAR(30) NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_mentions_one_target CHECK ((comment_id IS NULL) <> (post_id IS NULL))
);
CREATE UNIQUE INDEX ux_mentions_comment_user ON mentions (comment_id, mentioned_user_id) WHERE comment_id IS NOT NULL;
CREATE UNIQUE INDEX ux_mentions_post_user ON mentions (post_id, mentioned_user_id) WHERE post_id IS NOT NULL;
CREATE INDEX ix_mentions_user ON mentions (mentioned_user_id, created_at);

-- Só usuários comuns (papel USER) bloqueiam e são bloqueados. Bloqueios que envolvem organizadores ou
-- administradores deixam de existir.
DELETE FROM user_blocks b
USING users u
WHERE (u.id = b.blocker_id OR u.id = b.blocked_id)
  AND u.role <> 'USER';

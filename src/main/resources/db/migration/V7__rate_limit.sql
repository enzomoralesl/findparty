-- Rate limit distribuído (app.rate-limit.store=postgres): um contador por chave e janela fixa.
-- UNLOGGED: dado descartável, sem custo de WAL (perde-se num crash do banco, o que é aceitável).
CREATE UNLOGGED TABLE rate_limit_counters (
    bucket_key   VARCHAR(200) NOT NULL,
    window_start TIMESTAMPTZ  NOT NULL,
    hits         INT          NOT NULL,
    PRIMARY KEY (bucket_key, window_start)
);
CREATE INDEX ix_rate_limit_counters_window ON rate_limit_counters (window_start);

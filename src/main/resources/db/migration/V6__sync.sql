CREATE TABLE sync_runs (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider      VARCHAR(40)  NOT NULL,
    trigger_type  VARCHAR(20)  NOT NULL CHECK (trigger_type IN ('SCHEDULED', 'MANUAL')),
    triggered_by  BIGINT REFERENCES users (id),
    cities        VARCHAR(1000),
    status        VARCHAR(20)  NOT NULL CHECK (status IN ('RUNNING', 'SUCCESS', 'PARTIAL', 'FAILED')),
    started_at    TIMESTAMPTZ  NOT NULL,
    finished_at   TIMESTAMPTZ,
    fetched       INT          NOT NULL DEFAULT 0,
    created       INT          NOT NULL DEFAULT 0,
    updated       INT          NOT NULL DEFAULT 0,
    skipped       INT          NOT NULL DEFAULT 0,
    failed        INT          NOT NULL DEFAULT 0,
    error_message VARCHAR(2000)
);
-- impede duas execuções simultâneas do mesmo provedor (funciona com várias instâncias)
CREATE UNIQUE INDEX ux_sync_runs_running ON sync_runs (provider) WHERE status = 'RUNNING';
CREATE INDEX ix_sync_runs_started ON sync_runs (started_at DESC);

CREATE TABLE sync_run_errors (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sync_run_id     BIGINT        NOT NULL REFERENCES sync_runs (id) ON DELETE CASCADE,
    external_id     VARCHAR(100),
    message         VARCHAR(2000) NOT NULL,
    payload_excerpt VARCHAR(2000),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_sync_run_errors_run ON sync_run_errors (sync_run_id);

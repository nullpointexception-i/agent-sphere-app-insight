-- Batch Excel import: files are persisted first and processed by background jobs.

CREATE TABLE IF NOT EXISTS insight_import_batch (
    id                BIGSERIAL PRIMARY KEY,
    tenant_id         BIGINT       NOT NULL,
    status            VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    total_files       INTEGER      NOT NULL DEFAULT 0,
    succeeded_files   INTEGER      NOT NULL DEFAULT 0,
    failed_files      INTEGER      NOT NULL DEFAULT 0,
    import_all_sheets BOOLEAN      NOT NULL DEFAULT TRUE,
    period            VARCHAR(10),
    message           VARCHAR(1000),
    delete_flag       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by        BIGINT,
    created_by_name   VARCHAR(128),
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        TIMESTAMP,
    finished_at       TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_import_batch_tenant
    ON insight_import_batch (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS insight_import_file (
    id               BIGSERIAL PRIMARY KEY,
    batch_id         BIGINT       NOT NULL,
    tenant_id        BIGINT       NOT NULL,
    file_name        VARCHAR(255) NOT NULL,
    content_type     VARCHAR(128),
    size_bytes       BIGINT       NOT NULL DEFAULT 0,
    file_hash        VARCHAR(64),
    content          BYTEA,
    status           VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    message          VARCHAR(1000),
    sheets_total     INTEGER      NOT NULL DEFAULT 0,
    sheets_succeeded INTEGER      NOT NULL DEFAULT 0,
    sheets_failed    INTEGER      NOT NULL DEFAULT 0,
    job_id           BIGINT,
    delete_flag      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by       BIGINT,
    created_by_name  VARCHAR(128),
    created_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP,
    finished_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_import_file_batch
    ON insight_import_file (batch_id);

CREATE INDEX IF NOT EXISTS idx_insight_import_file_status
    ON insight_import_file (tenant_id, status);

CREATE TABLE IF NOT EXISTS insight_import_result (
    id                 BIGSERIAL PRIMARY KEY,
    batch_id           BIGINT       NOT NULL,
    file_id            BIGINT       NOT NULL,
    tenant_id          BIGINT       NOT NULL,
    sheet_name         VARCHAR(255),
    dataset_id         BIGINT,
    dataset_version_id BIGINT,
    version            VARCHAR(64),
    row_count          BIGINT       NOT NULL DEFAULT 0,
    status             VARCHAR(20)  NOT NULL,
    message            VARCHAR(1000),
    delete_flag        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at         TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_import_result_file
    ON insight_import_result (file_id, id);

CREATE INDEX IF NOT EXISTS idx_insight_import_result_batch
    ON insight_import_result (batch_id, id);

-- Maps an imported dataset version to a pack object type and source sheet.
CREATE TABLE IF NOT EXISTS insight_pack_dataset_binding (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    pack_code           VARCHAR(64)  NOT NULL,
    object_type         VARCHAR(64)  NOT NULL,
    dataset_id          BIGINT,
    dataset_version_id  BIGINT,
    sheet_name          VARCHAR(256) NOT NULL,
    grain               VARCHAR(64),
    period_field        VARCHAR(128),
    status              VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by          BIGINT,
    created_by_name     VARCHAR(128),
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_pack_dataset_binding
    ON insight_pack_dataset_binding (tenant_id, pack_code, object_type, sheet_name)
    WHERE delete_flag = FALSE;

CREATE INDEX IF NOT EXISTS idx_insight_pack_dataset_binding_version
    ON insight_pack_dataset_binding (tenant_id, pack_code, dataset_version_id);

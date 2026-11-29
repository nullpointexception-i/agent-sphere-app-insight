-- Reviewed data contracts for pack object types and semantic fields.
CREATE TABLE IF NOT EXISTS insight_data_contract (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    pack_code       VARCHAR(64)  NOT NULL,
    contract_code   VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    scope           VARCHAR(64),
    version         VARCHAR(32)  NOT NULL DEFAULT '1.0.0',
    fields          JSONB,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    updated_by      BIGINT,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_data_contract
    ON insight_data_contract (tenant_id, pack_code, contract_code, version)
    WHERE delete_flag = FALSE;

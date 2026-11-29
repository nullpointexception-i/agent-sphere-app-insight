-- Business proposals and plans are first-class records, not aliases of scenarios/actions.
CREATE TABLE IF NOT EXISTS insight_proposal (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    title           VARCHAR(255) NOT NULL,
    finding_id      BIGINT,
    scenario_id     BIGINT,
    owner           VARCHAR(128),
    summary         VARCHAR(2000),
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    due_date        DATE,
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_proposal_tenant
    ON insight_proposal (tenant_id, status);

CREATE TABLE IF NOT EXISTS insight_plan (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    title           VARCHAR(255) NOT NULL,
    owner           VARCHAR(128),
    period          VARCHAR(16),
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    target          VARCHAR(2000),
    measure         VARCHAR(2000),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_plan_tenant
    ON insight_plan (tenant_id, period, status);

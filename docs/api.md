# Insight API

Base path: `/industry/insight` in the cluster, `http://localhost:8082` locally.
All `/api/v1/insight/**` routes require `Authorization: Bearer <AS token>`.
Write methods (`POST` / `PUT` / `PATCH`) additionally require an AS role of `ADMIN`, `TENANT_ADMIN`, or `ANALYST`; reads are available to any active tenant member.

## Datasets and mappings

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/insight/datasets/import/preview` | Parse an Excel sheet without persisting |
| POST | `/api/v1/insight/datasets/import` | Persist a sheet as a dataset version |
| GET | `/api/v1/insight/datasets/{id}/mappings` | Read semantic field mappings |
| PUT | `/api/v1/insight/datasets/{id}/mappings` | Replace semantic field mappings |
| GET | `/api/v1/insight/datasets/{id}/quality` | Latest quality check results |
| POST | `/api/v1/insight/datasets/{id}/quality` | Run null-ratio / duplicate-key checks |

## Metrics and overview

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/overview?datasetVersionId=` | First-screen metrics and findings |
| GET | `/api/v1/insight/metrics/{code}?datasetVersionId=` | Execute one registered metric |

Registered metrics: `REV`, `GM`, `CONTRIB`, `OTD`, `AR`.

## Findings

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/findings?datasetVersionId=` | List persisted findings (falls back to a preview scan) |
| POST | `/api/v1/insight/findings/scan?datasetVersionId=` | Re-run D01 / D02 / D06 and persist evidence |
| PATCH | `/api/v1/insight/findings/{id}` | Change status: `PENDING`, `ACKNOWLEDGED`, `RESOLVED` |
| GET | `/api/v1/insight/findings/{id}/evidence` | Evidence chain for one finding |

Rules:

- `D01` negative contribution;
- `D02` negative gross profit;
- `D06` receivable amount with positive overdue days.

## Reports and jobs

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/insight/reports` | Build a report from current metric values |
| GET | `/api/v1/insight/reports?period=` | List reports |
| GET | `/api/v1/insight/reports/{id}` | Report JSON |
| GET | `/api/v1/insight/reports/{id}/html` | Rendered HTML report |
| POST | `/api/v1/insight/jobs` | Enqueue `FINDING_SCAN`, `REPORT_BUILD`, `JDBC_SYNC` |
| GET | `/api/v1/insight/jobs?status=` | List recent jobs |
| GET | `/api/v1/insight/jobs/{id}` | Job state |
| POST | `/api/v1/insight/jobs/{id}/cancel` | Cancel a queued or running job |

Jobs are stored in `insight_job` and claimed with `FOR UPDATE SKIP LOCKED`.
Workers run inside `insight-api` on a bounded pool (`insight.job.poll-interval-ms`).

## JDBC data sources

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/datasources` | Registered data sources |
| POST | `/api/v1/insight/datasources/jdbc` | Register a table and enqueue a sync |
| POST | `/api/v1/insight/datasources/{id}/sync` | Re-sync an existing JDBC source |

The password is never stored: `passwordEnv` names a backend environment variable.
Table and column identifiers are validated against `[A-Za-z_][A-Za-z0-9_]*`.

## Audit

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/audit?limit=50` | Recent audit records for the current tenant |

## MCP endpoint

`POST /mcp` speaks JSON-RPC 2.0 with read-only tools.

Headers:

- `X-AS-Service-Token`
- `X-AS-Tenant`
- `X-AS-User`
- `X-AS-Ts` (epoch seconds, ±60s) — required when `INSIGHT_MCP_REQUIRE_SIGNATURE=true`
- `X-AS-Signature` (Base64 HMAC-SHA256 of `tenant:user:ts`) — required when `INSIGHT_MCP_REQUIRE_SIGNATURE=true`

`INSIGHT_MCP_REQUIRE_SIGNATURE` defaults to `false` so AgentSphere's static MCP
`authConfig` can call the endpoint with the service token and identity headers.
Enable signature verification for deployments where the MCP client can compute
per-request signatures.

Tools:

| Tool | Arguments |
|---|---|
| `insight_query_metric` | `metricCode`, `datasetVersionId` |
| `insight_list_findings` | `datasetVersionId`, optional `ruleId`, `status` |
| `insight_get_report` | `reportId` |

Write operations are intentionally not exposed over MCP; they run through jobs.

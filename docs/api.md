# Insight API

Base path: `/industry/insight` in the cluster, `http://localhost:8082` locally.
All `/api/v1/insight/**` routes require `Authorization: Bearer <AS token>` except `/health`.

Write methods (`POST` / `PUT` / `PATCH`) require an AS role listed in
`insight.security.write-roles` (default `ADMIN,TENANT_ADMIN,ANALYST`; override with
`INSIGHT_WRITE_ROLES`). Reads are available to any active tenant member.

## Datasets and mappings

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/insight/datasets/import/preview` | Parse an Excel sheet without persisting |
| POST | `/api/v1/insight/datasets/import` | Persist a sheet as a dataset version |
| GET | `/api/v1/insight/datasets` | Datasets with latest version summary |
| GET | `/api/v1/insight/datasets/versions?datasetId=` | Version list for release/activation |
| POST | `/api/v1/insight/datasets/versions/{id}/publish` | Publish a version and activate its dataset |
| GET | `/api/v1/insight/datasets/{id}/mappings` | Read semantic field mappings |
| PUT | `/api/v1/insight/datasets/{id}/mappings` | Replace semantic field mappings |
| GET | `/api/v1/insight/datasets/{id}/quality` | Latest quality check results |
| POST | `/api/v1/insight/datasets/{id}/quality` | Run null-ratio / duplicate-key checks |
| GET | `/api/v1/insight/model/summary?datasetVersionId=` | Entities, mappings, metric definitions, relations |

## Metrics and overview

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/overview?datasetVersionId=` | First-screen metrics and findings |
| GET | `/api/v1/insight/metrics` | Registered metric definitions, including limitations |
| GET | `/api/v1/insight/metrics/{code}?datasetVersionId=` | Execute one registered metric |
| GET | `/api/v1/insight/metrics/{code}/series?datasetVersionId=` | Values across dataset versions |
| GET | `/api/v1/insight/metrics/{code}/breakdown?datasetVersionId=&dimension=order_line` | Grouped values by semantic dimension |

Registered metrics: `REV`, `GM`, `CONTRIB`, `OTD`, `AR`.

## Findings and evidence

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

## Reports and templates

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/report-templates` | List report templates |
| POST | `/api/v1/insight/report-templates` | Create a template with ordered sections |
| PUT | `/api/v1/insight/report-templates/{id}` | Update a template and increment its version |
| POST | `/api/v1/insight/report-templates/{id}/publish` | Publish a template |
| POST | `/api/v1/insight/reports` | Build a report snapshot from metrics, findings, and actions |
| GET | `/api/v1/insight/reports?period=` | List reports |
| GET | `/api/v1/insight/reports/{id}` | Report JSON snapshot |
| GET | `/api/v1/insight/reports/{id}/compare?againstId=` | Metric and finding differences between snapshots |
| GET | `/api/v1/insight/reports/{id}/html` | Rendered HTML report |

Report sections: `SUMMARY`, `METRICS`, `FINDINGS`, `ACTIONS`. Generated reports keep
the template version, section list, metric values, and findings at generation time;
template updates do not rewrite history.

## Actions and audit

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/actions?status=` | Action items |
| POST | `/api/v1/insight/actions` | Create an action from a finding or manually |
| PATCH | `/api/v1/insight/actions/{id}` | Move `OPEN → IN_PROGRESS → PENDING_REVIEW → CLOSED` |
| GET | `/api/v1/insight/audit?limit=50` | Recent audit records for the current tenant |

## Knowledge and methods

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/knowledge?keyword=` | Reviewed knowledge items |
| POST | `/api/v1/insight/knowledge` | Create a draft knowledge item |
| POST | `/api/v1/insight/knowledge/{id}/publish` | Publish a knowledge item |
| PATCH | `/api/v1/insight/knowledge/{id}` | Move to `DRAFT`, `PUBLISHED`, or `ARCHIVED` |
| GET | `/api/v1/insight/methods?keyword=` | Analysis methods |
| POST | `/api/v1/insight/methods` | Create a method with ordered steps |
| PUT | `/api/v1/insight/methods/{id}` | Update a method and increment its version |
| POST | `/api/v1/insight/methods/{id}/publish` | Publish a method |
| POST | `/api/v1/insight/methods/{id}/run?datasetVersionId=` | Check inputs and return gaps |

## Scenarios, readiness, and budgets

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/scenarios` | Saved scenarios |
| POST | `/api/v1/insight/scenarios/preview` | Calculate without saving |
| POST | `/api/v1/insight/scenarios` | Calculate and save a scenario |
| GET | `/api/v1/insight/readiness?datasetVersionId=` | History, coverage, quality, validation gaps |
| GET | `/api/v1/insight/budgets?year=&datasetVersionId=` | Budget targets with actuals and variance |
| POST | `/api/v1/insight/budgets` | Create a budget target |
| PATCH | `/api/v1/insight/budgets/{id}` | Move `DRAFT → SUBMITTED → APPROVED → CLOSED` |

Scenario assumptions are percentage changes between `-50` and `100`:
`priceChangePct`, `volumeChangePct`, `costChangePct`. The calculation is deterministic:
`revenue = baseRevenue × (1 + volume) × (1 + price)` and
`grossProfit = revenue − baseCost × (1 + volume) × (1 + cost)`.

## Trace, delivery, cash, and strategy

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/trace?datasetVersionId=&keyword=` | Search imported rows by object, document, or keyword |
| GET | `/api/v1/insight/trace/deliveries?datasetVersionId=` | Delivered and on-time quantities by order line |
| GET | `/api/v1/insight/trace/cashflow?datasetVersionId=` | Receivable ageing by order line |
| GET | `/api/v1/insight/strategy?datasetVersionId=` | Prioritised risk signals derived from rules and metrics |

## Jobs

| Method | Path | Purpose |
|---|---|---|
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

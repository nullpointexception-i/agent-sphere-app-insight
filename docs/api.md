# Insight API

Base path: `/industry/insight` in the cluster, `http://localhost:8082` locally.
All `/api/v1/insight/**` routes require `Authorization: Bearer <AS token>` except `/health`.

Write methods (`POST` / `PUT` / `PATCH`) require an AS role listed in
`insight.security.write-roles` (default `ADMIN,TENANT_ADMIN,ANALYST`; override with
`INSIGHT_WRITE_ROLES`). Reading raw source rows (drill-down and evidence) is open to every
authenticated user of the tenant; see ADR 0006. Tenant row-level isolation still applies.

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

## Monthly fulfillment

`POST /api/v1/insight/datasets/import/preview` proposes `sales.mapping.tableType` and returns `fulfillmentSummaries` with monthly totals and original worksheet rows. Send the confirmed rules in file order as `salesMappings` to `POST /api/v1/insight/datasets/import/batch`. A week number is not a date: supply `period` (`YYYY-MM`) when neither a business date nor an internal reporting month is present.

| Table | Reviewed fields | Quantity shown in the monthly release |
|---|---|---|
| `inventory` | `opening_inventory`, `closing_inventory` (converted to CNY) | Mean opening and closing balance in CNY |
| `picking` | `picking_lines`, `picking_error_lines` (nonnegative whole lines) | Total picking lines, not worksheet row count or currency |

Review candidates with `GET /api/v1/insight/datasets/monthly-releases?period=` and confirm with `POST /api/v1/insight/datasets/monthly-releases` (`period`, `baseVersionId`, `ids`, `carryIds`). Use the returned monthly `datasetVersionId` for execution, not any of the source IDs. `INVENTORY_TURNOVER_DAYS` requires `inventory` and `cost` from this selection and uses calendar days in the business month. `PICKING_ACCURACY` requires only `picking` and weights by total lines. A missing source yields `MISSING_INPUT`; a zero denominator yields `NOT_CALCULABLE`. The result's `basis.inputs` and `basis.sourceVersionIds` retain the calculation and selection after corrections.

## Metrics and overview

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/insight/pack-metrics/{code}/execute?packCode=manufacturing&period=&datasetVersionId=` | Run a pack metric, including `DIRECT_COST`, `GROSS_MARGIN`, `INVENTORY_TURNOVER_DAYS` and `PICKING_ACCURACY`, on a confirmed monthly release |
| GET | `/api/v1/insight/pack-metrics/results/{id}` | Read the saved period, selected versions, inputs and ratio operands |
| GET | `/api/v1/insight/pack-metrics/results/{id}/cost-rows?page=1&size=20` | Read the original cost worksheet rows under current detail permissions (maximum 100 per page) |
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

## Reports

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/v1/insight/reports/catalog` | Pack-driven perspective/chapter catalog (16 perspectives, enabled flag per phase) |
| POST | `/api/v1/insight/reports/generate` | Freeze the published month and enqueue deterministic chapter composition (`requestId`, `period`, `perspective`, `sections`) |
| POST | `/api/v1/insight/reports/{id}/retry` | Re-freeze inputs from the current published release and recompose selected chapters |
| GET | `/api/v1/insight/reports?period=&perspective=` | History list (new-catalog reports only, newest first, limit 50); metadata only, `jsonBody` is null here — load the snapshot by id |
| GET | `/api/v1/insight/reports/{id}` | Report metadata plus the frozen snapshot (`jsonBody`); the UI renders chapters from it |
| GET | `/api/v1/insight/reports/{id}/drill?sheet=&month=` | Read-only frozen source rows behind a chart; `sheet` may be a landed table name or a `computed:` view (monthly-basis, period-sources, forecast-ledger, history-basis, backtest, candidates, deviation, overdue-recovery) |
| POST | `/api/v1/insight/jobs/{id}/cancel` | Cancel a running generation job |

Chapters are composed by the deterministic rule engine (ADR 0008); there is no AS writing
path, outline confirm/suggest channel, template management, ranking drill or HTML export.
Export is the browser print of the in-app report view (ADR 0007). Legacy three-perspective
reports were purged by migration V92 (ADR 0009). Progress is polled through
`GET /reports/{id}` (`jsonBody.chapters[].status`); missing inputs stay `MISSING_INPUT`
with 待取数 presentation, never zero-filled.

Phase 2/3 adds the specialty layouts: D01 sales (8 chapters / 16 pages), D06 manufacturing
(5 chapters / 19 pages) and the three sector boards (metric chapters + cross-month review).
Specialty chapters carry `facts.pages[]` (pageKey/title/conclusion/facts); each series declares
`chartType` (bar/line/columns/bars/ring/stack/pair/delta/waterfall/rank) rendered as ECharts SVG.
Presentation tables trim landed binary floating-point tails (scale > 6) to two decimals;
deliberate precision (rates, unit prices) and the read-only drill rows stay untouched.
The sales review reconciles prior-month overdue recovery against current collections
(`computed:overdue-recovery`) with a per-receivable cap. All 16 perspectives are enabled.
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

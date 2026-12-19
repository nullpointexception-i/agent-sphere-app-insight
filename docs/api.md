# Insight API

Base path: `/industry/insight` in the cluster, `http://localhost:8082` locally.
All `/api/v1/insight/**` routes require `Authorization: Bearer <AS token>` except `/health`.

Write methods (`POST` / `PUT` / `PATCH`) require an AS role listed in
`insight.security.write-roles` (default `ADMIN,TENANT_ADMIN,ANALYST`; override with
`INSIGHT_WRITE_ROLES`). Reading raw manufacturing or payment lines additionally requires a
current AS role explicitly listed in `INSIGHT_COST_DETAIL_ROLES` or `INSIGHT_ORDER_DETAIL_ROLES`,
respectively. Both grants are empty by default (`403`). Neither a report perspective nor
report authorship grants this access.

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

## Reports and templates

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/insight/report-templates` | List report templates |
| POST | `/api/v1/insight/report-templates` | Create a template with ordered sections |
| PUT | `/api/v1/insight/report-templates/{id}` | Update a template and increment its version |
| POST | `/api/v1/insight/report-templates/{id}/publish` | Publish a template |
| POST | `/api/v1/insight/reports` | Build a legacy snapshot; monthly chapters and monthly templates are not accepted |
| GET | `/api/v1/insight/reports/perspectives` | Monthly perspectives and selectable chapter codes |
| GET | `/api/v1/insight/reports/rankings/options?period=&datasetVersionId=` | Complete sales dimensions for this published month and explicit version |
| GET | `/api/v1/insight/reports/{id}/rankings/{ranking}/groups/{group}/orders` | Authorized payment lines for one saved group, using 1-based ranking and group positions |
| POST | `/api/v1/insight/reports/outline/suggest` | Preview an AS-proposed outline edit for the current writer; no persistence or report generation |
| POST | `/api/v1/insight/reports/outline/confirm` | Validate an explicit published version and ordered selection without generating |
| POST | `/api/v1/insight/reports/generate` | Revalidate and freeze a confirmed outline and enqueue its AS chapter-writing agent tasks |
| GET | `/api/v1/insight/reports?period=` | List reports |
| GET | `/api/v1/insight/reports/{id}` | Report JSON snapshot |
| GET | `/api/v1/insight/reports/{id}/compare?againstId=` | Metric and finding differences between snapshots |
| GET | `/api/v1/insight/reports/{id}/html` | Rendered HTML report |

`POST /reports/outline/confirm` may carry an ordered `metricResultIds` list for the
selected results. The response echoes only positive, distinct IDs; this is a preview
selection and does not create a report. The monthly generation request must carry the
same IDs, and generation rechecks each ID against the tenant, period, published version,
scope and metric definition instead of falling back to a newer result.

For an [approved outline assistant](runbook.md#outline-suggestions-off-by-default),
`POST /reports/outline/suggest` accepts a nonblank `instruction` (up to 500 characters),
`period`, `datasetVersionId`, `perspective`, the optional pair `templateId` and
`templateVersion`, and a `current` object. Example `current`:
`{"sections":["ORDER_VALUE"],"sectionTitles":{},"salesRankings":[]}`.
The response repeats the month, version, perspective and template reference and supplies
`before` and `after` in the same format. Only `before` can have no chapters. Titles are
plain text overrides of at most 120 characters for selected sections only. Ranking
rules must be available for that release and perspective. The result is not a saved
report or permission to generate one. Discard it after any context or draft change.
Apply rechecks the proposed sections and rankings via `/reports/outline/confirm` before
editing the local checklist; final outline confirmation remains a distinct action.
Invalid input or an obsolete selection returns 400. Missing write or AS authorization
returns 401/403. Unconfigured AS, timeout, empty or invalid content and upstream errors
return 503 with a stable reason code and no partial suggestion.

For a monthly report, send the confirmed `period`, `datasetVersionId`, `scope: ALL`,
`perspective: SALES` and `sections: [ORDER_VALUE]` to `/reports/generate`, along with
`packCode`, `metricResultIds` containing the single reviewed AOV result ID, and a fresh
UUID `requestId` per confirmation. Reuse that UUID on transport retries. Optional
`templateId` and `templateVersion` must identify the same tenant's Sales template;
`sectionTitles` holds final title overrides. The server ignores caller identity fields.
Read the returned report ID via `GET /reports/{id}`. `GENERATING` has no downloadable
HTML. `DRAFT` with `jsonBody.chapter.status=VERIFIED` has saved HTML. `FAILED` has
only a draft with a failure reason (`jsonBody.chapter.error`); it cannot be reviewed or
published. `jsonBody` is a JSON string with a `jobId` and immutable `metrics` references.
Each chapter is written by one AS agent task; the snapshot persists the submitter's SSO
`subject` (an identity reference, never a token) and per-chapter `taskId`/`taskSubmittedAt`
so any worker resumes polling after a restart. Chapters run in parallel under a per-chapter
wall-clock deadline; cancel, expiry and failure stop the AS tasks best-effort.
See [the AS deployment prerequisites](runbook.md#monthly-report-writing-off-by-default).

Sales rankings are optional. Send the final ordered `salesRankings` rules to **both**
confirmation and generation, for example
`[{"metricCode":"REFUND_RATE","dimension":"sales_channel","limit":5}]`.
A Sales template stores only reusable rules in `displayParams.salesRankings`; it does
not override the final selection. Combine `SALES_REVENUE` or `REFUND_RATE` with an
available `product_code` or `sales_channel` once each. Limits are integers from 1 to 20.
The snapshot freezes the rules, sales table version, metric definition and aggregate
groups, sorted by decreasing value then group key, with undefined ratios last. The
saved HTML includes group totals and calculation rules, never individual orders.

The online orders endpoint accepts only the report ID and positions. For example,
`/reports/58/rankings/1/groups/2/orders` reads the second group of the first saved
ranking. It resolves the original monthly version and sales table from the report,
not the current selection, checks the tenant and detail role, then reconciles the
participating lines with the frozen totals. Each line contains only `rowNo` (original
worksheet row), `orderNo`, `grossGmv` and `refundAmount` in CNY. The response must not
be cached. Reading a report or its HTML does not retrieve these lines.

Legacy report sections: `SUMMARY`, `METRICS`, `FINDINGS`, `ACTIONS`. Generated reports keep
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

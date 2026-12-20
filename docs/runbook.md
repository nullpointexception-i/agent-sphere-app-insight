# Insight Runbook

## Components

- `insight-api` (Spring Boot, port 8082): datasets, metrics, findings, reports, jobs, MCP.
- `insight-ui` (Umi, port 80 in the image): qiankun slave at `/apps/insight/`.
- Postgres `5434` and Redis `6381` locally; managed middleware in the cluster.

No separate worker: background jobs run inside `insight-api`.

## Required environment

| Variable | Purpose |
|---|---|
| `INSIGHT_DB_HOST/PORT/NAME/USERNAME/PASSWORD` | Business database |
| `AS_BASE_URL` | AgentSphere base URL for token introspection |
| `AS_SERVICE_TOKEN` / `AS_HMAC_SECRET` | Service identity when calling AS introspect |
| `INSIGHT_SERVICE_TOKEN` / `INSIGHT_HMAC_SECRET` | Expected AS credentials on `/mcp` |
| `INSIGHT_COST_DETAIL_ROLES` | Comma-separated AS roles authorized to inspect cost worksheet rows. Empty by default; confirm the role grant before enabling. Aggregate review does not grant row access. |
| `INSIGHT_JOB_POLL_MS` | Job poll interval (default 3000) |
| `INSIGHT_WRITE_ROLES` | AS role codes allowed to write (default `ADMIN,TENANT_ADMIN,ANALYST`) |
| `INSIGHT_ORDER_DETAIL_ROLES` | Comma-separated AS role codes approved for online order lines. Empty denies all, including report authors. Configure only after confirming access with the environment owner. |
| `SOURCE_DB_PASSWORD` (example) | Password referenced by a JDBC data source |

Secrets live in the `insight-secrets` Kubernetes Secret or a local `.env` file.
Never put secrets in `insight_datasource.config`; only the environment variable name is stored.

## Monthly report writing (off by default)

Chapter writing runs as **AS agent tasks** (`POST /api/v1/api/tasks`, one task per chapter,
polled to completion). AS persists task execution logs and results; the business has
**accepted this retention** (decision 2026-12-20, ADR 0001). The integration is still
opt-in and fail-closed: missing configuration rejects every chapter before any request.
See `docs/adr/0001-chapter-writing-via-as-agent-tasks.md` for the boundary and rejected
alternatives.

- The approved `AS_BASE_URL` uses a protected transport. AS authorizes this tenant and each
  current SSO caller. **AS-side provisioning (data operations, no AS code change):** every
  user who generates reports must own an enabled agent instance whose `businessType`
  matches `insight.as.chapter.business-type`; AS picks the newest such instance of the
  task's SSO user. Keep the instance system prompt minimal ("write the chapter strictly
  from the task input contract"); the full writing contract travels in the task input.
  Do **not** bind Insight MCP data tools to this instance — the agent must use only the
  frozen facts in the task context.
- Set Spring properties under `insight.as.chapter`: `tenant-id` (one approved tenant),
  `provider-code` (must match the user's AS identity), `business-type` (the AS instance
  resource), `identity-confirmed=true` **only** if `GET /api/v1/sso/me` returns the
  unambiguous, raw caller subject for this provider and tenant, and
  `retention-accepted=true` **only** after the environment owner confirms the retention
  stance above. `task-timeout-seconds` defaults to `600` (AS accepts 60–14400);
  `chapter-deadline` defaults to `15m` and covers AS queue wait as well as execution
  (AS does not time queued tasks); `poll-interval` defaults to `3s`. Never put caller
  credentials into these settings.
- The server uses the incoming Bearer only once per submission, for AS identity lookup.
  The resolved SSO **subject** (an identity reference, not a token) is persisted in the
  report snapshot together with each chapter's AS task id and submission time. Any worker
  can claim the job and resume polling after a restart; a crash between AS task creation
  and local persistence can duplicate at most one task per chapter (orphan tasks are
  harmless: the agent has no write tools). The queued payload contains only the report ID.
- Each task carries `goal`, `config`, `context` and `expectedOutput` (a loose JSON Schema
  of the four-field chapter contract). **AS renders only `goal` + `config` +
  `expectedOutput` into the model prompt; `context` is stored and returned but never
  rendered** (verified against the real AS task `request_body` during ticket 02 acceptance).
  The model-facing writing contract therefore travels via `config`, rendered as Markdown
  sections: the `instructions` plus the citation payload embedded as a JSON **string**
  (the renderer keeps scalar strings verbatim, which guarantees the byte-exact citation
  echo the verifier requires; nesting the payload as an object would flatten it into
  headings and break the echo). `context` retains `requestId`, `period`, `perspective` and
  the structured `input` for AS-side tracing only. The citation payload is chapter-shaped
  string fields: a `citation` object for the single Order Value chapter (`section`,
  `metricCode`, `resultId`, `metricVersion`, `datasetVersionId`, `period`, `asOf`, `scope`,
  `status`, `numerator`, `denominator`, `value`, `unit`), a `citations` array for narrative
  chapters, or a `citation` array for cost/expense chapters (each entry carries the
  identity, period, scope, status, value and unit fields, with `section` for cost/expense
  and `reason` for narrative). No raw records, free-form titles or physical columns are
  sent. `MonthlyReportIT` asserts `config.sections` carries the instructions and the exact
  citation payload, so dropping `config` (reverting to context-only) fails the suite.
- The required task result (`resultJson`) is exactly one JSON object with four fields:
  the unchanged citation payload under the same name and shape as the input (`citation`
  object, `citation` array, or `citations` array), Chinese `analysis`, `verification`
  beginning with “需核实”, and `recommendation` beginning with “建议”. The `analysis`
  markers follow the chapter `instructions`: `[[netGmv]]`, `[[paidOrders]]`,
  `[[orderValue]]` once each in that order for Order Value, one `[[METRIC_CODE]]` per
  computable metric for narrative chapters, and no markers for cost/expense. No other
  fields, numbers, executable markup, invented comparisons or causal claims. **Never
  trust the AS task status**: AS may report `COMPLETED` with a non-contract
  `{"reply": ...}` payload when its own refine stage fails. Insight verifies the citation
  and constrained prose before replacing the markers and escaping the HTML; the HTML is
  always rendered server-side from the frozen snapshot.
- Cancellation, chapter deadline expiry and task failure trigger a **best-effort**
  `POST /api/v1/api/tasks/{id}/stop`: AS marks a timed-out task FAILED but does not stop
  the underlying run, so Insight stops it explicitly. Stop failures only log; the local
  chapter state machine never depends on them.

To validate locally, run `INSIGHT_IT=true mvn -o -Dtest=MonthlyReportIT test` in the backend against a disposable PostgreSQL database with all `INSIGHT_DB_*` connection settings supplied (the suite uses fixed months and is not re-runnable against a dirty database). This test replaces AS HTTP endpoints only. For independent authorized acceptance, use the workspace to publish a redacted paid-sales month, calculate AOV, select Sales → Order Value only, confirm, generate, and reopen by report ID. Check the response body, fact, cutoff, evidence and HTML against the same calculation; verify the AS task's `createdBy` is the real submitting user, that a failed chapter retries, and that cancelling stops the AS tasks. Record approved instance/prompt version and sanitized evidence separately; a local fixture is not AS acceptance.

## Outline suggestions (off by default)

Outline suggestions stay on the synchronous completions channel (latency-sensitive
single-turn preview). AS also retains completions input/output; enable only with the
same accepted-retention stance. Reuse `insight.as.chapter.tenant-id`, `provider-code`,
`identity-confirmed` and `retention-accepted` above. In addition set
`insight.as.outline.business-type` to the AS-approved outline resource (different from
chapter writing), `insight.as.outline.retention-accepted=true` only after that resource
is approved, and `insight.as.outline.timeout` (default `45s`, maximum `90s`). A chapter
resource alone never enables suggestions.

The synchronous call uses the same SSO lookup and completions contract. The resource must consume `{{input}}`: `instruction` and `current` (including the user's titles) are untrusted data, `perspective`, `period`, `catalog`, `metrics`, `dimensions`, `maxLimit` constrain the request, and `instructions` defines the output. Do not enter sensitive data. Insight does not attach result values, source rows, report history or template contents beyond the current draft. No queued job or stored conversation is needed.

Require AS `content` to be a string containing just the complete proposed `sections`, `sectionTitles` and `salesRankings` object described in [the API](api.md), retaining all unrequested settings. Reject unsupported requests with `{}`. Unknown fields, unchanged drafts, malformed titles, unavailable combinations or empty selections cannot be applied. In an approved workspace, verify a title change and a top-five product revenue rule together: preview, cancel, repeat, apply and confirm; check that editing or switching month, version, perspective or template invalidates the preview. Check the manual path after a failure. Record the AS resource and prompt versions and redacted results separately from the `MonthlyReportIT` HTTP fixtures and UI test responses.

## Deploy

1. Build and push `insight-api` and `insight-ui` images.
2. Update `k8s/02-backend.yaml` and `k8s/03-frontend.yaml` image tags.
3. Apply namespace, backend, frontend, then ingress.
4. Confirm readiness: `GET /actuator/health` returns `UP`.
5. Verify Flyway ran: latest versions are `V1`–`V12`.
6. Open `/apps/insight/` from AgentSphere and check the identity alert shows the AS tenant.

## Troubleshooting

| Symptom | Check |
|---|---|
| UI shows `identity_unavailable` | `AS_BASE_URL` reachable, service token/HMAC match AS |
| UI 401 on every call | Token missing or expired; reopen the app from AgentSphere |
| Jobs stay `QUEUED` | Poller disabled or pool saturated; check logs for `insight-job` |
| Jobs stay `RUNNING` | Worker crashed; stale locks are released after 120s |
| JDBC sync fails | Password env var missing, table/column names use unsupported characters, or the DB is unreachable |
| Quality checks all WARN | Null ratio above 20% or duplicated order-line keys in the import |
| MCP 401 | Token mismatch, timestamp outside ±60s, or HMAC payload mismatch |

## Local smoke test

```bash
# Middleware
cd agent-sphere-app-insight/agent-docker-middleware && docker compose up -d

# Backend
cd agent-sphere-app-insight
mvn test
mvn spring-boot:run

# UI
cd ../agent-sphere-app-insight-ui
npm run biome && npm run lint && npm test && npm run build

# API smoke (optionally authenticated)
cd ../agent-sphere-app-insight
node scripts/smoke-test.mjs
AS_TOKEN=<token> DATASET_VERSION_ID=<id> node scripts/smoke-test.mjs
```

The UI runs standalone with a mock shell; data calls need a valid AS token.

## Performance notes

- `V12` adds a GIN index on `insight_dataset_row.data` for trace search and
  tenant/time indexes for reports and findings.
- List endpoints are capped (`50`–`200` rows) and breakdown queries are limited to
  `50` groups. Use dataset versions and periods to narrow queries instead of paging
  large tenant-wide scans.
- Dataset import writes JSONB rows in batches; keep workbooks under the 20 MB
  multipart limit and split very large files per period.
- Report generation reads metrics, findings, and actions for one dataset version;
  historical reports are snapshots and are not recomputed on read.

## Local AS integration

1. Start AS middleware, backend (`:8080`), and UI (`:8000`).
2. Start insight Postgres (`:5434`), backend (`:8082`), and UI (`:8001`).
3. In AS, create an `EXTERNAL` application with `entryMode=MICRO` and
   `entryUrl=http://localhost:8001/apps/insight/`.
4. Create a `CHAT` scene and set `config={"chat":{"agentInstanceId":<id>}}`.
5. Ensure the instance has a model route; chat-session creation fails without one.
6. Open the app from the AS app center. The insight UI uses memory history, so the
   host URL does not need to match `/apps/insight`.
7. Verify the overview request:
   `GET http://localhost:8000/industry/insight/api/v1/insight/overview`.
   The AS UI dev proxy forwards it to `:8082`; in the cluster the ingress does the same.

## Model provider for chat

1. Create a tenant provider (`POST /api/v1/model/providers?scope=tenant`) and an
   API key (`POST /api/v1/model/api-keys`), then activate it with
   `PUT /api/v1/model/providers/{id}/active-key`.
2. Create a route (`POST /api/v1/model/routes`) with `modelName=deepseek-chat`,
   `company=deepseek`, and the desired token limits.
3. Bind the route to the insight instance (`agent_instance.model_route_id`).
4. Create a chat session and confirm SSE `content_token` events carry `data.response`.

## MCP registration

1. Create the MCP server in AS:
   `POST /api/v1/capability/mcp` with `serverType=http`,
   `serverUrl=http://<insight-api>/mcp`, `accessMode=READ`, and an `authConfig`
   holding `X-AS-Service-Token`, `X-AS-Tenant`, and `X-AS-User`.
2. Test it with `POST /api/v1/capability/mcp/{id}/test`; expect 3 tools.
3. Bind it to the instance with `POST /api/v1/instance/instance-capabilities`
   (`capabilityType=mcp`, `capabilityId=<mcp id>`, `status=ENABLED`).
4. Ask the Agent to call `insight_query_metric`; verify a
   `agent_tool_call_record` row named `mcp_<id>_<index>` with `SUCCEEDED`.

## Controlled acceptance environment

Rules for multi-agent acceptance runs in the local workspace (learned from the
2026-12-19 ticket-27 acceptance; see `docs/agents/environment.md` for toolchain).

### Process ownership

1. Start long-lived services **detached from the agent session** (Windows:
   `Win32_Process.Create` via WMI, pattern in
   `insight-delivery-notes/as-remediation-20261219/start-as-detached.ps1`);
   session-bound background tasks get reaped under memory pressure and their
   owners wake up to "recover" them.
2. Tee every service log to a fixed path and record PID, owner, build SHA and
   config in a state file (e.g. `environment-state.json` in the evidence dir)
   before handing work to another agent.
3. Operate only processes you own. Before any restart, read the state file and
   probe health; a port conflict means another agent owns it — yield and record,
   never kill by guesswork. Ownership transfers are written to the state file
   and the evidence log.

### Memory budget

- Run heavy steps sequentially: backend tests, jest, builds, and browser
  generations never overlap.
- Stop services the current phase does not need (e.g. UI dev server during
  backend-only test runs).
- Known pre-existing jsdom failures on this machine are listed in
  `docs/agents/environment.md`; compare against that baseline instead of
  re-diagnosing them each run.

### Gate sentinels and evidence

- Gate sentinels use **production-shaped payloads** (full citation objects, real
  metric names). A simplified sentinel masked the F6 citation defect during
  AS remediation.
- Prove non-retention with a positive control: a retention-enabled resource
  must record the same marker, or the zero-hit assertion is uncalibrated.
- Evidence: one file per round plus a top-level index (round, verdict, SHA);
  mark superseded statements explicitly instead of relying on later corrections.
- Contract drift is caught early by `node scripts/smoke-test.mjs` with
  `AS_TOKEN` set (asserts the identity contract against the real AS, including
  `expiresAt`); tracker consistency by `node scripts/check-tracker.mjs`.



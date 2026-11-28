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
| `INSIGHT_JOB_POLL_MS` | Job poll interval (default 3000) |
| `SOURCE_DB_PASSWORD` (example) | Password referenced by a JDBC data source |

Secrets live in the `insight-secrets` Kubernetes Secret or a local `.env` file.
Never put secrets in `insight_datasource.config`; only the environment variable name is stored.

## Deploy

1. Build and push `insight-api` and `insight-ui` images.
2. Update `k8s/02-backend.yaml` and `k8s/03-frontend.yaml` image tags.
3. Apply namespace, backend, frontend, then ingress.
4. Confirm readiness: `GET /actuator/health` returns `UP`.
5. Verify Flyway ran: latest versions are `V1`–`V4`.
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
```

The UI runs standalone with a mock shell; data calls need a valid AS token.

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



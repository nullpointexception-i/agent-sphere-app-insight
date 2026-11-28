# agent-sphere-app-insight

Operations-analysis industry application embedded in AgentSphere as a qiankun slave.
It uses AS login, users, tenants, and roles; it stores no local accounts.

## Features

| Module | Status |
|---|---|
| Identity (AS token + introspect, 60s cache, fail closed) | ✅ |
| Excel preview / import / field mapping | ✅ |
| Metrics REV / GM / CONTRIB / OTD / AR with series and breakdowns | ✅ |
| Rules D01 / D02 / D06, evidence chain, finding status | ✅ |
| Report templates, sections, JSON / HTML snapshots, comparison | ✅ |
| Action items with review and close flow | ✅ |
| Reviewed knowledge items and reusable analysis methods | ✅ |
| Scenario calculation, readiness assessment, budgets | ✅ |
| Trace search, delivery, receivable ageing, strategy signals | ✅ |
| Background jobs (DB queue + `SKIP LOCKED` + bounded pool) | ✅ |
| JDBC read-only data source sync | ✅ |
| Data quality checks (null ratio / duplicate keys) | ✅ |
| Audit log | ✅ |
| MCP read-only tools (metric / findings / report) | ✅ |
| Chat page (AS chat-session + SSE) | ✅ |
| k8s / CI / Dockerfile | ✅ |

API details are in `docs/api.md`; operations are in `docs/runbook.md`; the
end-to-end checklist is in `docs/e2e-smoke.md`.

## Structure

```
agent-sphere-app-insight/          # backend (single Maven module)
  src/main/java/com/buukle/agent/insight/
    common/ config/ infra/ security/ mcp/
    module/{dataset,metric,finding,report,job,datasource,audit,ai,
            action,analysis,knowledge,method,scenario,readiness,trace,
            strategy,budget}
  agent-docker-middleware/         # local Postgres + Redis
  packs/operations/                # metric / rule / report / knowledge YAML
agent-sphere-app-insight-ui/       # frontend (React 19 + Umi 4 + qiankun slave)
  config/ src/pages/ src/components/ src/contracts/ src/locales/ src/services/ src/shell/
k8s/                               # deployment manifests
.github/                           # CI
docs/                              # API, runbook, E2E docs
scripts/                           # smoke-test.mjs
```

## Local startup

```bash
# Middleware: Postgres 5434 / Redis 6381 / pgAdmin 5052
cd agent-sphere-app-insight/agent-docker-middleware
docker compose up -d

# Backend :8082
cd ../agent-sphere-app-insight
mvn install -DskipTests
mvn spring-boot:run

# Frontend :8001 (base path /apps/insight/)
cd ../../agent-sphere-app-insight-ui
npm install
npm run dev
# open http://localhost:8001/apps/insight/
```

The UI runs standalone with a mock shell. Inside AgentSphere the host injects
`AsShellProps`; the UI never stores tokens in `localStorage` or URLs.

## Validation

```bash
# Backend
cd agent-sphere-app-insight && mvn test

# Frontend
cd agent-sphere-app-insight-ui
npm run biome && npm run lint && npm test && npm run build

# API smoke (optional token)
cd agent-sphere-app-insight
node scripts/smoke-test.mjs
AS_TOKEN=<token> DATASET_VERSION_ID=<id> node scripts/smoke-test.mjs
```

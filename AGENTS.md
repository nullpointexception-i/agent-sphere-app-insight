# AgentSphere App Insight — monorepo

## Response language

- Reply in Chinese by default; use another language only when the user explicitly asks.

## Global hard rules

- **No third-party brands**: never put the brand or domain of a specific third-party site we automate into code, comments, Javadoc, logs, docs, or test fixtures.
  - Use `example.com` / `host.example` for domains.
  - Generalize URL/path fingerprints into brand-free matching rules.
  - If real site data is unavoidable, move it to config and keep only the key + default in code.
- **Applied Flyway migrations are immutable**; add a new migration instead.
- **New Flyway migrations use English comments**; historical migrations are frozen.
- **AgentSphere is the only identity source**: no local login, user, tenant, or user-role tables. User, tenant, and roles come from AS claims only.
- **AS stores no insight business data**; this repository stores no AS user/tenant master data.
- **No BFF**: the UI calls AS chat APIs and the insight backend directly.
- **No cross-repo package dependencies**: no npm packages, Maven second-party packages, or git submodules shared between repos.
- **Background jobs run inside the backend process**; there is no separate worker service.
- **No cross-source federated joins**: land data into the mart first, then compute metrics.
- The backend and UI are independent projects: **no repo-root build, no repo-root lockfile**. Run commands inside each project.

## Repository layout and reading order

> P0 skeleton is in place (backend + UI + deploy). Keep changes within this layout; update this file when the tree intentionally changes.

| Directory | Description | Must read |
|---|---|---|
| `agent-sphere-app-insight/` | Java 21 / Spring Boot 3.4.3 backend | `agent-sphere-app-insight/AGENTS.md` |
| `agent-sphere-app-insight-ui/` | React 19 / UmiJS Max / qiankun slave | `agent-sphere-app-insight-ui/AGENTS.md` |
| `.github/` | CI / deploy workflows | - |
| `k8s/` | Namespace, middleware, backend, frontend, ingress manifests | - |
| `docs/` | Architecture notes and runbooks | - |

Backend is a single Maven module (jar); separation is by package:

```
com.buukle.agent.insight
  InsightApplication            # entry point
  common                        # ApiResponse, constants, exceptions
  config                        # properties, audit fill
  infra                         # persistence helpers
  security                      # introspect client/filter, claims cache
  mcp                           # MCP server + auth + tools
  module/
    dataset
    metric
    finding
    report
    job                         # DB queue + bounded executors
    datasource                  # Excel / JDBC / MCP / API adapters
    ai                          # chat bootstrap / agent-facing services
```

Layering inside a package: `controller → service → mapper/entity → dto`. Cross-package access only through service interfaces; controllers never reach mappers.

Backend root also owns:

- `agent-docker-middleware/` — local Postgres + Redis compose.
- `packs/operations/` — metrics, rules, reports, knowledge YAML.
- `Dockerfile` / `.dockerignore`.

UI root owns:

- `config/`, `src/pages/`, `src/components/`, `src/contracts/`, `src/locales/`, `src/shell/`.
- `Dockerfile` / `nginx.conf` / `.dockerignore`.

## Cross-project coding rules

- **Magic values**: no raw strings/numbers in business logic. Scope order: method-local → class `private static final` → module constants/`enum` → shared common. DB/API/event values are frozen: rename symbols only, never change values.
- **Enums**: persisted states use `*Status`/`*State`; events use `*Event`/`*EventType`; never use the same name for different meanings. Do not merge domain-specific `ACTIVE`/`FAILED` values into a universal status.
- **Method size**: consider splitting methods over 80 lines. Frontend: extract pure model logic first, then presentational components.
- **Comments are English**: code comments, Javadoc, and commit messages use English; user-facing copy lives in locale files.
- **No Chinese defaults**: never pass Chinese text as `defaultMessage`; every UI string uses an i18n key defined in both `zh-CN` and `en-US`.
- **Layering**: backend DDD modules depend one way only; frontend flows pages → components → hooks → services → constants. Subpackages must not import the facade class.
- **Identity**: AS issues opaque tokens. The backend validates them through `POST /api/v1/auth/introspect` and caches `sha256(token) → claims` for 60 seconds. `active=false` or `tenantStatus != ACTIVE` → 401/403; introspection timeout/5xx → fail closed. `tenantId` from request body or headers is ignored.
- **Frontend**: the qiankun slave uses only `AsShellProps` (`getToken/getUser/getTenant/getLocale/navigate/hasPermission/onContextChange`). Routes live under `basename`. Tokens stay in memory; never write them to `localStorage` or URLs. Chat calls AS directly (`chat-session → messages → SSE`); this repo does not proxy SSE.
- **Contracts**: the UI keeps `src/contracts/` and fixtures aligned with AS; the backend keeps matching DTOs. No cross-repo dependency. Validate required fields at runtime and run an E2E smoke test before release. Compatibility is gated by manifest `compatibleAs`, not by package versions.
- **MCP**: this repo is the MCP server; AS is the client. Tool input/output is defined by JSON Schema. Read-only tools may be bound to chat; write operations are allowed only in background jobs. Every call validates the service token, user/tenant headers, and the time window, then applies tenant row-level filtering.
- **Data**: metrics reference semantic fields, never physical columns exposed to the model. Every query carries `dataset_version` and `as_of`. Row-level filtering is injected in the query layer, not in prompts. No model-generated SQL.
- **Persistence**: use MyBatis-Plus (same as AgentSphere and Bole), not `JdbcTemplate`, in business services. Entities live in `module/*/entity`, mappers in `module/*/mapper`; JSONB columns use `JsonbTypeHandler`; JSONB aggregates are parameterized mapper statements.

## Local startup

```bash
# Backend :8082 (Postgres + Redis required)
cd agent-sphere-app-insight
mvn install -DskipTests
mvn spring-boot:run

# UI :8001
cd agent-sphere-app-insight-ui
npm install
npm run dev
```

- Ports are deliberately offset from AgentSphere and Bole: backend `8082`, UI `8001`, Postgres `5434`, Redis `6381`, pgAdmin `5052`.
- AgentSphere uses `8080/8000/5432/6379/5050`; Bole uses `8081/8000/5433/6380/5051`. The two UIs cannot both bind `8000`.
- The UI runs standalone with a mock shell; inside AS, `AsShellProps` is injected by the qiankun host.
- If the UI dev proxy forwards `/stream`, remove `Accept-Encoding` and set `Cache-Control: no-transform` for that route. **Do not remove**: SSE will stall or be buffered.
- Backend tests need no DB/Redis (MockMvc `standaloneSetup` + Mockito).- Validation order: `npm run biome` → `npm run lint` → `npm test`; backend `mvn test`.

## Middleware

- Postgres + Redis: `agent-sphere-app-insight/agent-docker-middleware/docker-compose.yml`.
- Default database `buukle_insight_20260101`; override with `INSIGHT_DB_HOST` / `INSIGHT_DB_PORT` / `INSIGHT_DB_NAME` / `INSIGHT_DB_USERNAME` / `INSIGHT_DB_PASSWORD` and `INSIGHT_REDIS_HOST` / `INSIGHT_REDIS_PORT`.
- Flyway migrations live in `agent-sphere-app-insight/src/main/resources/db/migration`. New migrations use English comments and are append-only.
- Every business table carries `tenant_id`, `status`, `delete_flag`, `created_by`, `created_by_name`, `created_at`, `updated_at`.

## Deployment (k3s / GitOps)

- Two images: `insight-ui` and `insight-api`. Manifests live in `k8s/`.
- Ingress paths: `/apps/insight` → `insight-ui`; `/industry/insight` → `insight-api`.
- Tags: `v1.0.NN-alpha`; take the latest with `git tag --sort=-v:refname` and increment.
- Release flow: build/push images → update the app manifest (`version`, `compatibleAs`) → roll out per tenant with canary and rollback.
- **No lint / test / typecheck in deploy**; run each project's checks before pushing.
- Secrets (DB, external data sources, AS service token, HMAC secret) live in Kubernetes Secrets or local env files; never in git or plain database columns.

## Git / environment

- GitHub flow: branch off `main` → PR. CI (`.github/workflows/ci.yml`) runs backend `mvn test` and UI typecheck + jest on push to main and PRs; Biome is not in CI — run it locally.
- Never commit: `node_modules`, `package-lock.json`, `dist`, `target`, `.env*`, `local-config/`, build outputs, or secrets.
- Do not copy AgentSphere or Bole business code/config into this repository; share behavior through contracts and APIs only.
- Windows toolchain quirks (Maven off PATH, python stub, mojibake fixture names, baseline jsdom failures): see `docs/agents/environment.md`. Avoid `gh pr/release` (`gh` not on PATH).
- Shell is Git Bash (POSIX sh): `java -version` writes to stderr, so exit code 1 does not mean failure.
- The current `.gitignore` contains a few legacy template entries (for example, a Chrome extension path); clean them up during scaffolding.

## Agent skills

### Issue tracker

Track issues and specs as local Markdown under `.scratch/`. See `docs/agents/issue-tracker.md`.

### Triage labels

Use the five default triage roles as issue statuses. See `docs/agents/triage-labels.md`.

### Domain docs

Before exploring the single-context operations analysis domain, read `docs/agents/domain.md`.

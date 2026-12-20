# agent-sphere-app-insight — backend

## Response language

- Reply in Chinese by default; use another language only when the user explicitly asks.

## Scope

- Operations-analysis business backend only: datasets, metrics, rules, evidence, reports, jobs, MCP tools.
- AgentSphere is the only identity source. This service stores no users, tenants, roles, or passwords.
- AS owns the application shell; this service owns business data and exposes tools to AS.

## Packages

Single Maven module (jar); separation is by package:

```
com.buukle.agent.insight
  InsightApplication            # entry point
  common                        # ApiResponse, constants, exceptions
  config                        # properties, audit fill
  infra                         # persistence helpers
  security                      # introspect client/filter, claims cache
  mcp                           # MCP server + auth + tools
  pack                          # industry pack manifest, registry, tenant binding
  module/
    dataset
    metric
    finding
    report
    job                         # DB queue + bounded executors
    datasource                  # Excel / JDBC / MCP / API adapters
    action
    analysis
    knowledge
    method
    scenario
    readiness
    trace
    strategy
    budget
    ai                          # chat bootstrap / agent-facing services
```

- Maven project: `agent-sphere-app-insight/pom.xml`.
- Package root: `com.buukle.agent.insight`.
- Layering inside a package: `controller → service → mapper/entity → dto`. Cross-package access only through service interfaces; controllers never reach mappers.

## Commands

```bash
# From agent-sphere-app-insight/
mvn install -DskipTests
mvn spring-boot:run
mvn test                                     # no DB/Redis required
mvn -Dtest=SomeTest test
```

- Backend port: `8082`.
- Local middleware: `agent-docker-middleware/docker-compose.yml` (Postgres `5434`, Redis `6381`).
- Flyway migrations: `src/main/resources/db/migration`.

## Chapter writing locally (off by default)

Chapter writing runs as AS agent tasks and is fail-closed: an unconfigured backend
rejects every generate with `AS_NOT_CONFIGURED` before any AS request. To exercise it
from a local backend, add these program arguments to the IntelliJ Spring Boot run
configuration (Run → Edit Configurations → Modify options → Program arguments), or pass
the same properties via `mvn spring-boot:run -Dspring-boot.run.arguments="..."`:

```
--insight.as.chapter.tenant-id=1
--insight.as.chapter.provider-code=insight-local
--insight.as.chapter.business-type=INSIGHT_MONTHLY_CHAPTER
--insight.as.chapter.identity-confirmed=true
--insight.as.chapter.retention-accepted=true
```

- Values above match the local acceptance workspace (tenant 1, provider `insight-local`).
  Each generating user still needs their own enabled AS instance whose businessType
  matches; AS selects instances by businessType + submitter.
- The two `=true` flags are operator attestations, not autodetected facts: raw-subject
  identity mapping verified via `GET /api/v1/sso/me`, and AS task-log/result retention
  accepted. Setting them locally is the local owner's confirmation; production values
  and confirmations live in deployment config, never per user.
- Gate semantics, provisioning and acceptance procedure: `docs/runbook.md`
  "Monthly report writing"; decision record: `docs/adr/0001-chapter-writing-via-as-agent-tasks.md`.

## Identity

- AS issues opaque tokens; this service validates them via `POST /api/v1/auth/introspect`.
- Cache `sha256(token) → claims` for 60 seconds.
- Required claims: `active`, `userId`, `tenantId`, `tenantStatus`, `roles`, `expiresAt`.
- `active=false` or `tenantStatus != ACTIVE` → 401/403; introspection timeout/5xx → fail closed.
- `tenantId` from request body or headers is ignored. Row-level filtering uses the claim only.
- Service-to-service calls from AS carry a service token plus `X-AS-User` / `X-AS-Tenant` / `X-AS-Ts` / `X-AS-Signature`; verify the HMAC and a ±60s window.

## Coding rules

- Java 21 / Spring Boot 3.4.3 / Maven; no wrapper, use system `mvn`.
- Persistence uses MyBatis-Plus (same as AgentSphere and Bole): entities in `module/*/entity`, mappers in `module/*/mapper`, no `JdbcTemplate` in business services. JSONB columns use `JsonbTypeHandler`; JSONB aggregates go through parameterized mapper methods.
- Comments and Javadoc are English only.
- No magic values; persisted states use `*Status` / `*State`, events use `*Event`.
- Methods over 80 lines should be evaluated for extraction.
- Every business table carries `tenant_id`, `status`, `delete_flag`, `created_by`, `created_by_name`, `created_at`, `updated_at`.
- Flyway migrations are append-only and use English comments.
- Metrics reference semantic fields, never physical columns exposed to the model.
- Every query carries `dataset_version` and `as_of`; no cross-source federated joins.
- No model-generated SQL; use parameterized queries/templates only.
- Jobs: `insight_job` + `FOR UPDATE SKIP LOCKED`; bounded executors per job type; separate `apiPool` and `jobPool`; support progress, cancel, retry, idempotency, graceful shutdown.

## Tests

- JUnit 5 + Mockito; no DB/Redis needed.
- Cover auth filter (missing/invalid/inactive/suspended/valid), introspect cache TTL, job claiming, metric formulas.
- Run `mvn test` before pushing.

## Guards

- `CollectionNullSafetyScanTest` scans every `src/main/java` tree and rejects null-unsafe collection usage: no-arg `Map.of()`, nullable getters/record accessors inside `Map.of` values, `List.of`/`Set.of`, `Collectors.toMap` keys, `map.get(nullableKey)`, and `null` literals.
- It covers both `getX()` and record accessors (`x()`). When a nullable field starts being used in these positions, add its accessor to `NULLABLE_ACCESSORS`.
- Keep `String.valueOf` / `Objects.toString` / `Optional.ofNullable` wrappers in place; the guard treats them as safe.
- Run the guard alone with `mvn -Dtest=CollectionNullSafetyScanTest test`.
- Industry pack manifests live in `src/main/resources/packs/<code>/manifest.yaml`; `PackRegistry` fails startup on unknown object types or duplicate codes.

## Deployment

- Image: `insight-api`; Dockerfile at `agent-sphere-app-insight/Dockerfile`.
- k8s manifests live in the repo-root `k8s/`.
- Ingress: `/industry/insight` → `insight-api`.
- No lint/test/typecheck in deploy; run checks locally.

# Local environment (Windows checkout)

Facts an agent cannot find by looking at the repo. Verified 2026-12-19.

## Toolchain

- Shell is Git Bash (POSIX sh), not PowerShell.
- `mvn` is NOT on PATH (PATH contains a stale, non-existent
  `/c/src/tools/apache-maven-3.9.11/bin`). Working Maven:
  `"$HOME/scoop/apps/maven/current/bin/mvn.cmd"` (3.10.3). Java 21 Temurin is
  the default `java`. `java -version` writes to stderr; exit-code quirks are
  normal.
- `python`/`python3` resolve to the non-functional Windows Store stub. Use
  Node or PowerShell for scripting.
- Node 24 / npm 11. No lockfile is committed; `npm install` resolves fresh.
- `gh` and `zip` are not on PATH. PowerShell
  `[System.IO.Compression.ZipFile]` reads zips.
- `~/.m2/repository` is populated; backend `mvn -o test` works offline.

## UI checks

- Fresh checkouts and worktrees: `npm install` then `npm run setup` BEFORE
  `npm run lint` (lint = typecheck; tsc needs the generated `.umi` types).
- `npm run biome` is `biome check --write` and MUTATES files — run it on
  changed files only; revert unrelated formatting (pre-existing offender:
  `src/services/chatEvents.ts`).
- Heavy jsdom suites fail on this Windows machine at baseline (memory
  pressure, ~5s/30s timeouts). Suites observed failing identically at
  baseline b113713: reportHistory, metricsTrend, fulfillment,
  metricReportIdentity, monthlyRelease, expenseEvidence, metricInclude,
  costEvidence, reportOutline. Runner mode changes the count (7–9).
  The authoritative test is an isolated baseline rerun of the failing
  suites, not this list; new/changed suites must pass.

## Data and fixtures

- `docs/202612/` filenames are mojibake on disk (encoding mismatch). Enumerate
  via Glob/PowerShell and pass paths as arguments; never retype them. The
  approved 14-metric sample is `企业经营指标展示Demo.xlsx` (seven business
  tables; values match spec §3.1 cell-level).
- Acceptance evidence lives outside the repo:
  `C:/D/my_work/insight-delivery-notes/acceptance-20261219/` (evidence.md +
  per-round files) and `as-remediation-20261219/` (AS gate remediation).
- Local AS workspace: admin/admin123 (tenant1, USER role granted for
  acceptance); accept2/tenant2 for cross-tenant checks. Password login only
  during acceptance — real OIDC login refreshes display_subject and breaks
  the raw-subject gate.

## Services and ports

- insight: backend 8082, UI 8001, PG 5434, Redis 6381, pgAdmin 5052.
- AS: backend 8080, UI 8000, PG 5432, Redis 6379. Bole uses 8081/5433/6380.
- Acceptance process-ownership and memory rules: `docs/runbook.md`
  "Controlled acceptance environment".

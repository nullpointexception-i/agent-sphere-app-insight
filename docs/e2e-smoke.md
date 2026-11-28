# End-to-end smoke checks

Run after deploying or after changing contracts. The script hits insight-api only;
qiankun host behaviour is verified in the AS workspace drawer.

## Prerequisites

- insight-api reachable at `INSIGHT_BASE_URL` (default `http://localhost:8082`).
- Postgres/Redis running and Flyway migrations applied.
- An AS access token for authenticated checks (opened from the AS workspace or
  copied from a local login). Never commit the token.

## Run

```bash
cd agent-sphere-app-insight
node scripts/smoke-test.mjs
AS_TOKEN=<token> DATASET_VERSION_ID=<id> node scripts/smoke-test.mjs
```

The script checks health, identity resolution, overview, metrics, report templates,
reports, datasets and versions, model summary, methods, scenarios, budgets, actions,
knowledge, and audit. With `DATASET_VERSION_ID` it also checks series, breakdown,
quality, readiness, strategy, trace, deliveries, and cashflow.

## Manual qiankun checklist

1. Open the AS workspace drawer and load `/apps/insight`; the shell must pass
   `getToken/getUser/getLocale`.
2. Confirm the sidebar keeps the four primary menus plus "More analysis & settings".
3. Open Ask, send one question, and confirm the analysis is saved to History.
4. Import a workbook, map fields, run quality, and publish the version.
5. Generate a report from a published template and compare it with an older report.
6. Run an analysis method and confirm missing-evidence gaps are shown.
7. Preview and save a scenario; confirm the values match the formula in `api.md`.
8. Open Trace, Deliveries, Cash Outlook, Budget, and Strategy with the same version.
9. Sign in with a read-only role and confirm `POST`/`PUT`/`PATCH` return `403`.

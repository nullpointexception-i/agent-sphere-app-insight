# Ledger metrics land as generic JSONB rows and compute in the closed engine on monthly release

The 68-metric current-caliber pack (ADR 0003) needs ~36 source tables that do not fit the existing typed workbook entities. We decided to land every new 业务表 as generic DatasetRow JSONB rows under a dataset version, governed by per-table semantic field contracts, and to aggregate them with parameterized JSONB mapper statements — no physical table per sheet. The closed declarative MetricFormulaEngine grows ledger primitives (conditional sums, distinct counts, month-end snapshots, quarter-to-date, opening balances, max-of-ratios) instead of per-metric Java calculators, so every caliber stays pack configuration with a formula snapshot on each result. Recomputation is triggered by monthly data-version publish as a bounded in-process job (new METRIC_COMPUTE job type) that writes immutable results (value, numerator, denominator, source versions) for the released month; pages only read results, and the UI "重新取数" action retries the read, never recomputes. Data corrections flow through new table versions → publish → recompute.

## Considered Options

- **Typed physical tables per sheet**: 36+ migrations and entity/mapper boilerplate, and every workbook evolution becomes a schema change. Rejected; JSONB rows plus contracts keep landing config-driven.
- **Per-metric Java calculators**: flexible but scatters calibers across code, breaks "caliber is configuration" and formula-snapshot traceability, and needs a release for every caliber tweak. Rejected.
- **Compute on page access**: results would drift with query timing and could not be frozen for reports. Rejected; publish is the single computation trigger.

## Consequences

- JSONB aggregation performance rests on parameterized statements and targeted indexes; hot aggregates may later be materialized, but the source of truth stays the landed rows.
- Sheet→table mapping, header contracts and month attribution live in pack config; import validates headers/required columns/period parsing and rejects the whole file on any error (prototype convention).
- 月度目标 lands both as a source table (for attainment formulas) and syncs to MetricGoal with direction on publish; conflicts surface as "目标冲突，核对版本".
- The first covered month's opening inventory is 0 by explicit caliber convention (ledger-9); later months use prior month-end INV, and a missing prior month-end yields 待取数, never zero-fill.

# Metric values are recomputed from landed business tables; precomputed summaries are verification samples only

The 指标表现 redesign (design spec 2026-12-22) introduces a 68-metric pack on the current-caliber (现行口径) rules: tax-exclusive amounts, month attribution by sign-off / promise / receipt date, dedup and snapshot semantics over ~36 source tables. The shipped workbook also contains precomputed summary sheets (指标月值 / 指标复算) and the rules JSON carries sample month values, but those snapshots drift from the raw ledgers in 15 places (refunds, June/July inventory and payables, August R&D milestone). We decided that metric values are always recomputed from the landed 业务表 by the backend engine, and that the raw ledgers in the workbook are the single numeric authority: precomputed sheets and JSON sample months are 验算样本 used only for cross-checking, never imported as metric results, and any drift resolves to the ledger recomputation. The new pack replaces the old Demo-caliber manufacturing pack (tax-inclusive GMV ÷ 1.13, payment-month attribution) on this page; already-frozen metric results and historical monthly reports keep their original snapshots.

## Considered Options

- **Import 指标月值 as metric results**: cheap and instantly matches the demo, but values could not be recomputed after a data correction, could not support group recomputation or two-period comparisons, and would break the traceability rule that every result carries its computation basis. Rejected.
- **Keep the Demo-caliber pack and map the new data onto it**: the two calibers disagree on tax, month attribution and refund handling; forcing the new ledgers into the old formulas would silently change what every number means. Rejected.

## Consequences

- The formula engine must grow ledger-aggregation primitives (conditional sums, distinct counts, snapshot lookups, quarter-to-date, opening balances, max-of-ratios) while staying a closed declarative evaluator — no model-generated SQL.
- Acceptance anchors are derived from ledger recomputation, not from the design mock or the JSON samples; known mock contradictions (e.g. library OTIF 41.67% vs overview 83.33%) are treated as mock errors.
- Aging buckets follow the 账龄分组 column of 月末应收账龄 (未逾期 / 逾期1-30天 / 逾期31-60天 in this workbook); the mock's "逾期60天以上" slice does not exist in the data.
- OEE is computed from 设备 OEE依据 (the landed source); the SIM 设备运行日志 variant (82.3386% vs 82.3390%) belongs to the report-side helper sheets and is not landed this round.
- 实际回款 (PAID) sums only 业务类型=销售回款 inflows; the mock's cash-inflow series including 价保暂收 is a different concept and is not used for the PAID card.

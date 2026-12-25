# Report forecasts present next-period (M+1) predictions bound by cutoff month

The prototype's forecast pages present "next-period key-metric forecasts": a report for month M shows predictions made at M for M+1, with rolling backtests and next-month deviation checks. Phase 1 bound forecast_model_recompute by 预测月 (target month), so a report for M actually showed the prediction for M made at M-1. We decided to bind the forecast recompute table by 截止月 (cutoff month) instead: the published chain for M carries the rows produced at M targeting M+1, and every perspective (including the Phase 1 ones) presents next-period forecasts. A pack-level mapping translates forecast codes to metric codes (e.g. OTIF to OTD/DUE_LINE_OTIF, OUTPUT to MFG_OUTPUT, UNIT_COST to UNIT_MFG, OH_RATE to OH) so forecast and actual series can share one chart.

## Considered Options

- **Keep target-month binding (Phase 1 behavior)**: no migration of meaning, but the report would show a stale prediction for the current month instead of the actionable next-period one, diverging from the prototype and mixing two calibers once D01/D06 pages follow the prototype. Rejected.
- **Read the M+1 published chain for forecasts**: keeps the binding but requires a future month to be published before its ledger data exists (e.g. 2027-01), which the release model does not guarantee. Rejected.

## Consequences

- Forecast blocks are reproducible from the report month's own frozen chain; no cross-month version reads.
- Phase 1 perspectives change forecast presentation caliber; frozen historical reports keep their original snapshots.
- The 2027-01 sealed validation rows remain inspectable as backtest evidence rather than as a live forecast input.

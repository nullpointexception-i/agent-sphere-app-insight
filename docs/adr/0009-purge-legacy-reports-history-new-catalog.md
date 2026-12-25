# Legacy three-perspective reports are purged; history keeps only new-catalog reports

The shipped report rows are all old-model (ENTERPRISE/SALES/MANUFACTURING, Demo-caliber 14 metrics) snapshots whose numbers disagree with the ledger-caliber mart. Product decision 2026-12-24: remove them outright. We decided an append-only Flyway migration physically deletes all legacy-model insight_report rows across tenants, and the legacy generation/outline/review/HTML-export endpoints and UI (outline workspace, iframe preview, review panel) are removed; the history list/Drawer stays but only serves new-catalog reports. reviewStatus columns remain without review interaction; insight_job rows are internal and untouched.

## Considered Options

- **Keep legacy reports readable** (snapshot-immutability precedent): rejected — Demo-caliber numbers beside ledger-caliber reports mislead readers, and the product explicitly chose removal.
- **Hide instead of delete**: rejected — the decision is removal, and a dormant legacy render path is the hardest state to maintain.

## Consequences

- Deletion is irreversible and was explicitly confirmed; git and DB backups are the only recovery.
- 月报快照 immutability applies to new-catalog reports; history reads by id and never overlays current config selections.

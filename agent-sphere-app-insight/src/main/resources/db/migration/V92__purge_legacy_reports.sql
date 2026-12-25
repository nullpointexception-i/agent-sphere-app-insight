-- Purge legacy three-perspective reports (ADR 0009): their Demo-caliber snapshots disagree
-- with the ledger-caliber mart and the product decision is removal, not hiding.
DELETE FROM insight_report;

-- New-catalog reports carry their perspective code for history filtering.
ALTER TABLE insight_report ADD COLUMN IF NOT EXISTS perspective VARCHAR(64);

-- Findings track the accountable owner and remediation deadline.
ALTER TABLE insight_finding ADD COLUMN IF NOT EXISTS owner_name VARCHAR(128);
ALTER TABLE insight_finding ADD COLUMN IF NOT EXISTS due_date DATE;

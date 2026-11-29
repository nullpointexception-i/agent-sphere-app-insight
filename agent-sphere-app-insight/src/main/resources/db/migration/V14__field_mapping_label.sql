-- V14: keep the original column label and normalize non-ASCII semantic fields.
-- Imported Excel headers can be Chinese; semantic fields must stay ASCII identifiers.

ALTER TABLE insight_field_mapping
    ADD COLUMN IF NOT EXISTS label VARCHAR(256);

UPDATE insight_field_mapping
SET label = physical_column
WHERE label IS NULL;

UPDATE insight_field_mapping
SET semantic_field = 'unmapped_' || id
WHERE semantic_field !~ '^[A-Za-z][A-Za-z0-9_]*$';

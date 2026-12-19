-- Preserve immutable monthly report template versions and perspective-specific settings.

ALTER TABLE insight_report_template
    ADD COLUMN IF NOT EXISTS template_key VARCHAR(80);

ALTER TABLE insight_report_template
    ADD COLUMN IF NOT EXISTS perspective VARCHAR(32);

ALTER TABLE insight_report_template
    ADD COLUMN IF NOT EXISTS section_titles JSONB;

ALTER TABLE insight_report_template
    ADD COLUMN IF NOT EXISTS display_params JSONB;

UPDATE insight_report_template
SET template_key = 'legacy-' || id
WHERE template_key IS NULL;

UPDATE insight_report_template
SET perspective = 'LEGACY'
WHERE perspective IS NULL;

CREATE INDEX IF NOT EXISTS idx_insight_report_template_current
    ON insight_report_template (tenant_id, perspective, template_key, version DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_report_template_version
    ON insight_report_template (template_key, version)
    WHERE template_key IS NOT NULL;

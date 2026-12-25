import { useIntl } from '@umijs/max';
import { Alert, Button, Checkbox, Tag, Typography } from 'antd';
import {
  checkedCount,
  sectionTitle,
} from '@/components/reportConfig/reportConfigModel';
import type { ReportSectionDef } from '@/constants/reportCatalog';
import styles from './ReportConfig.module.css';

export interface SectionChecklistProps {
  sections: ReportSectionDef[] | undefined;
  checked: Record<string, boolean>;
  top5: Record<string, boolean>;
  renamed: Record<string, string>;
  onToggle: (key: string, checked: boolean) => void;
  onSelectAll: () => void;
  onClear: () => void;
}

/** Multi-select report content cards with select-all / clear operations. */
export function SectionChecklist({
  sections,
  checked,
  top5,
  renamed,
  onToggle,
  onSelectAll,
  onClear,
}: SectionChecklistProps) {
  const intl = useIntl();
  const t = (name: string, values?: Record<string, number>) =>
    intl.formatMessage({ id: `pages.reports.config.${name}` }, values);

  if (!sections?.length) {
    return <Alert type="info" showIcon title={t('checklist.empty')} />;
  }

  const count = checkedCount(sections, checked);
  return (
    <section aria-label={t('checklist.title')}>
      <div className={styles['insight-checklist-head']}>
        <span className={styles['insight-checklist-title']}>
          {t('checklist.title')}
        </span>
        <Typography.Text type="secondary">
          {t('checklist.count', { checked: count, total: sections.length })}
        </Typography.Text>
        <span className={styles['insight-checklist-ops']}>
          <Button
            type="link"
            size="small"
            autoInsertSpace={false}
            disabled={count === sections.length}
            onClick={onSelectAll}
          >
            {t('checklist.selectAll')}
          </Button>
          <Button
            type="link"
            size="small"
            autoInsertSpace={false}
            disabled={count === 0}
            onClick={onClear}
          >
            {t('checklist.clear')}
          </Button>
        </span>
      </div>
      <div className={styles['insight-check-grid']}>
        {sections.map((section) => {
          const on = Boolean(checked[section.key]);
          const cardClass = [
            styles['insight-check-card'],
            on ? styles['insight-check-card-on'] : '',
          ]
            .filter(Boolean)
            .join(' ');
          return (
            <Checkbox
              key={section.key}
              className={cardClass}
              checked={on}
              onChange={({ target }) => onToggle(section.key, target.checked)}
            >
              <span className={styles['insight-cc-title']}>
                {sectionTitle(section, renamed)}
                {top5[section.key] ? (
                  <Tag color="blue">{t('checklist.top5')}</Tag>
                ) : null}
              </span>
              <div className={styles['insight-cc-desc']}>{section.desc}</div>
            </Checkbox>
          );
        })}
      </div>
    </section>
  );
}

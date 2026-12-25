import { useIntl } from '@umijs/max';
import {
  Alert,
  App,
  Button,
  Card,
  DatePicker,
  Segmented,
  Select,
  Spin,
  Typography,
} from 'antd';
import dayjs from 'dayjs';
import { useEffect, useState } from 'react';
import { OneSentenceConfig } from '@/components/reportConfig/OneSentenceConfig';
import {
  applyConfigOps,
  canGenerate,
  clearSections,
  initialConfigState,
  type ReportConfigState,
  scopeKindLabelKey,
  sectionsFor,
  selectAllSections,
  selectObject,
  setPeriod,
  toggleSection,
} from '@/components/reportConfig/reportConfigModel';
import { SectionChecklist } from '@/components/reportConfig/SectionChecklist';
import {
  catalogFromPerspectives,
  REPORT_SCOPE_ORDER,
  type ReportCatalogData,
  type ReportScope,
} from '@/constants/reportCatalog';
import { useApiErrorText } from '@/hooks/useApiErrorText';
import { getLedgerReview, getReportCatalog } from '@/services/insight';
import { useShell } from '@/shell/context';
import styles from './ReportConfig.module.css';

const PERIOD_FORMAT = 'YYYY-MM';

export interface ReportSelection {
  perspective: string;
  period: string;
  sections: string[];
}

/**
 * Design-spec config card for the monthly report. Perspective/chapter cascades and
 * selectable months come from the backend pack catalog and published releases;
 * 确定 hands the selection to the page for generation (ticket 06).
 */
export function ReportConfigCard({
  onGenerate,
}: {
  onGenerate?: (selection: ReportSelection) => void;
} = {}) {
  const intl = useIntl();
  const apiErrorText = useApiErrorText();
  const { message } = App.useApp();
  const shell = useShell();
  const token = shell.getToken();
  const [catalog, setCatalog] = useState<ReportCatalogData | null>(null);
  const [state, setState] = useState<ReportConfigState | null>(null);
  const [error, setError] = useState<string | null>(null);
  const t = (name: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.reports.config.${name}` }, values);

  useEffect(() => {
    if (!token) return;
    let alive = true;
    setError(null);
    void (async () => {
      try {
        const [vo, review] = await Promise.all([
          getReportCatalog(token),
          getLedgerReview(token),
        ]);
        if (!alive) return;
        const data = catalogFromPerspectives(vo.perspectives, review.periods);
        setCatalog(data);
        setState(initialConfigState(data, dayjs().format(PERIOD_FORMAT)));
      } catch (e) {
        if (alive) setError(apiErrorText(e));
      }
    })();
    return () => {
      alive = false;
    };
  }, [token]);

  if (error) {
    return (
      <Card title={t('title')} style={{ marginBottom: 16 }}>
        <Alert
          type="error"
          showIcon
          message={t('loadError')}
          description={error}
        />
      </Card>
    );
  }
  if (!catalog || !state) {
    return (
      <Card title={t('title')} style={{ marginBottom: 16 }}>
        <Spin tip={t('loading')} />
      </Card>
    );
  }

  const update = (fn: (current: ReportConfigState) => ReportConfigState) =>
    setState((prev) => (prev ? fn(prev) : prev));
  const sections = sectionsFor(catalog, state.scope, state.objectKey);
  const kindLabel = intl.formatMessage({ id: scopeKindLabelKey(state.scope) });
  const objects = catalog.objects[state.scope];

  return (
    <Card
      title={t('title')}
      extra={<Typography.Text type="secondary">{t('extra')}</Typography.Text>}
      style={{ marginBottom: 16 }}
    >
      <OneSentenceConfig
        sections={sections}
        checked={state.checked}
        resetKey={`${state.scope}:${state.objectKey}:${state.period}`}
        onApply={(ops) => update((current) => applyConfigOps(current, ops))}
      />
      <Segmented
        options={REPORT_SCOPE_ORDER.map((scope) => ({
          value: scope,
          label: t(`scope.${scope}`),
        }))}
        value={state.scope}
        onChange={(value) =>
          update((current) => {
            const scope = value as ReportScope;
            const first =
              catalog.objects[scope].find(
                (key) => catalog.enabled[key] !== false,
              ) ??
              catalog.objects[scope][0] ??
              '';
            return selectObject(current, catalog, scope, first);
          })
        }
      />
      <div className={styles['insight-form-row']} style={{ marginTop: 16 }}>
        {state.scope === 'enterprise' ? null : (
          <div className={styles['insight-field']}>
            <Typography.Text>{kindLabel}</Typography.Text>
            <Select
              aria-label={kindLabel}
              style={{ width: 200 }}
              value={state.objectKey}
              options={objects.map((objectKey) => ({
                value: objectKey,
                label: catalog.names[objectKey] ?? objectKey,
                disabled: catalog.enabled[objectKey] === false,
              }))}
              onChange={(objectKey) =>
                update((current) =>
                  selectObject(current, catalog, current.scope, objectKey),
                )
              }
            />
          </div>
        )}
        <div className={styles['insight-field']}>
          <Typography.Text>{t('period.label')}</Typography.Text>
          <DatePicker
            picker="month"
            aria-label={t('period.label')}
            allowClear={false}
            value={state.period ? dayjs(state.period, PERIOD_FORMAT) : null}
            disabledDate={(current) =>
              !catalog.months.includes(current.format(PERIOD_FORMAT))
            }
            onChange={(value) => {
              if (!value) return;
              update((current) =>
                setPeriod(current, value.format(PERIOD_FORMAT)),
              );
            }}
          />
          <Typography.Text type="secondary">{t('period.hint')}</Typography.Text>
        </div>
      </div>
      <SectionChecklist
        sections={sections}
        checked={state.checked}
        top5={state.top5}
        renamed={state.renamed}
        onToggle={(key, checked) =>
          update((current) => toggleSection(current, key, checked))
        }
        onSelectAll={() =>
          update((current) => selectAllSections(current, catalog))
        }
        onClear={() => update(clearSections)}
      />
      <div className={styles['insight-cfg-foot']}>
        <Button
          type="primary"
          autoInsertSpace={false}
          disabled={!canGenerate(state, sections, catalog)}
          onClick={() => {
            if (onGenerate) {
              onGenerate({
                perspective: state.objectKey,
                period: state.period,
                sections: (sections ?? [])
                  .filter((section) => state.checked[section.key])
                  .map((section) => section.key),
              });
            } else {
              message.info(t('generatePending'));
            }
          }}
        >
          {t('generate')}
        </Button>
      </div>
    </Card>
  );
}

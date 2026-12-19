import { useIntl } from '@umijs/max';
import { Alert, Card, Descriptions, Select, Space, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { MetricVersionPicker } from '@/components/MetricVersionPicker';
import { PageShell } from '@/components/PageShell';
import { useMetricPeriod, usePeriod } from '@/context/PeriodContext';
import {
  getMetricPerformance,
  getPackMetricDefinitions,
  type PackMetricDefinition,
  type PackMetricResult,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function TrustedPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const { period } = usePeriod();
  const { version } = useMetricPeriod();
  const [definitions, setDefinitions] = useState<PackMetricDefinition[]>([]);
  const [code, setCode] = useState('SALES_REVENUE');
  const [result, setResult] = useState<PackMetricResult | null>(null);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    let active = true;
    getPackMetricDefinitions(token, packCode)
      .then((items) => {
        if (!active) return;
        setDefinitions(items);
        if (items.length) {
          setCode((current) =>
            items.some((item) => item.code === current)
              ? current
              : items[0].code,
          );
        }
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [packCode, token]);

  useEffect(() => {
    setResult(null);
    if (!token || !period || !version || !code) return;
    let active = true;
    setFailed(false);
    getMetricPerformance(token, packCode, period, version)
      .then((items) => {
        if (active) {
          setResult(items.find((item) => item.metricCode === code) ?? null);
        }
      })
      .catch(() => {
        if (active) {
          setResult(null);
          setFailed(true);
        }
      });
    return () => {
      active = false;
    };
  }, [code, packCode, period, token, version]);

  return (
    <PageShell
      title={t('pages.trusted.title')}
      description={t('pages.trusted.description')}
    >
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        title={t('pages.trusted.hintTitle')}
        description={t('pages.trusted.hint')}
      />
      <MetricVersionPicker />
      <Card size="small" style={{ marginBottom: 16 }}>
        <Space wrap>
          <Select
            value={code}
            options={definitions.map((item) => ({
              value: item.code,
              label: `${item.name} (${item.code})`,
            }))}
            onChange={setCode}
            style={{ width: 260 }}
            placeholder={t('pages.metrics.name')}
          />
        </Space>
      </Card>

      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.trusted.failed')}
        />
      ) : null}

      {result ? (
        <Card size="small" title={t('pages.trusted.resultTitle')}>
          <Descriptions column={2} size="small">
            <Descriptions.Item label={t('pages.metrics.code')}>
              {result.metricCode}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.metrics.value')}>
              {result.value === null ? '-' : result.value.toLocaleString()}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.metrics.unit')}>
              {result.unit ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('common.status')}>
              <Tag>{result.status}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.trusted.datasetVersion')}>
              {result.datasetVersionId}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.trusted.asOf')}>
              {result.asOf ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.metrics.numerator')}>
              {result.numerator?.toLocaleString() ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.metrics.denominator')}>
              {result.denominator?.toLocaleString() ?? '-'}
            </Descriptions.Item>
          </Descriptions>
        </Card>
      ) : null}
    </PageShell>
  );
}

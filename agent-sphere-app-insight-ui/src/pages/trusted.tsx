import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  InputNumber,
  Select,
  Space,
} from 'antd';
import { useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { getMetric, type MetricResult } from '@/services/insight';
import { useShell } from '@/shell/context';

const METRIC_OPTIONS = ['REV', 'GM', 'CONTRIB', 'OTD', 'AR'].map((value) => ({
  value,
  label: value,
}));

export default function TrustedPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [code, setCode] = useState('REV');
  const [versionId, setVersionId] = useState<number>(() => {
    const raw = localStorage.getItem('insight.datasetVersionId');
    return raw ? Number(raw) : 0;
  });
  const [result, setResult] = useState<MetricResult | null>(null);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const query = async () => {
    if (!token || !versionId) {
      setFailed(true);
      return;
    }
    setBusy(true);
    setFailed(false);
    try {
      setResult(await getMetric(token, code, versionId));
    } catch {
      setResult(null);
      setFailed(true);
    } finally {
      setBusy(false);
    }
  };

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
      <Card size="small" style={{ marginBottom: 16 }}>
        <Space wrap>
          <Select
            value={code}
            options={METRIC_OPTIONS}
            onChange={setCode}
            style={{ width: 160 }}
          />
          <InputNumber
            min={1}
            value={versionId || undefined}
            onChange={(value) => setVersionId(value ?? 0)}
            placeholder={t('pages.trusted.versionPlaceholder')}
            style={{ width: 200 }}
          />
          <Button type="primary" loading={busy} onClick={() => void query()}>
            {t('pages.trusted.run')}
          </Button>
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
              {result.code}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.metrics.value')}>
              {result.value === null ? '-' : result.value.toLocaleString()}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.metrics.unit')}>
              {result.unit}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.trusted.datasetVersion')}>
              {result.datasetVersion}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.trusted.asOf')}>
              {result.asOf ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.trusted.rowCount')}>
              {result.rowCount}
            </Descriptions.Item>
          </Descriptions>
        </Card>
      ) : null}
    </PageShell>
  );
}

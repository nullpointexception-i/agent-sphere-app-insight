import { useIntl, useNavigate } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  Select,
  Space,
  Table,
  Tag,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  createAction,
  getStrategy,
  type StrategyResult,
  saveScenario,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function StrategyPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [data, setData] = useState<StrategyResult | null>(null);
  const [severity, setSeverity] = useState('');
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getStrategy(token, datasetVersionId)
      .then((value) => {
        if (active) {
          setData(value);
          setFailed(false);
        }
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId]);

  const signals = data?.signals ?? [];
  const filteredSignals = severity
    ? signals.filter((item) => item.severity === severity)
    : signals;
  const countBy = (value: string) =>
    signals.filter((item) => item.severity === value).length;

  const convert = async (signal: StrategyResult['signals'][number]) => {
    if (!token) return;
    try {
      await createAction(token, {
        title: `${signal.code} · ${signal.objectKey ?? '-'}`,
        datasetVersionId: datasetVersionId || undefined,
      });
      setSeverity(severity);
    } catch {
      setFailed(true);
    }
  };

  const convertToScenario = async (
    signal: StrategyResult['signals'][number],
  ) => {
    if (!token || !datasetVersionId) return;
    try {
      await saveScenario(token, {
        name: `${signal.code} · ${signal.objectKey ?? '-'}`,
        datasetVersionId,
        scenarioType: 'JOINT',
        priceChangePct: 0,
        volumeChangePct: 0,
        costChangePct: 0,
      });
      setSeverity(severity);
    } catch {
      setFailed(true);
    }
  };

  return (
    <PageShell
      title={t('menu.strategy')}
      description={t('pages.strategy.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.strategy.failed')}
        />
      ) : null}
      {!datasetVersionId ? (
        <Alert type="info" showIcon title={t('common.noDataset')} />
      ) : (
        <>
          <Space style={{ marginBottom: 12 }} wrap>
            <Button onClick={() => navigate('/deliveries')}>
              {t('menu.deliveries')}
            </Button>
            <Button onClick={() => navigate('/cashflow')}>
              {t('menu.cashflow')}
            </Button>
            <Button onClick={() => navigate('/proposals')}>
              {t('menu.proposals')}
            </Button>
            <Select
              allowClear
              value={severity || undefined}
              placeholder={t('pages.strategy.severity')}
              onChange={(value) => setSeverity(value ?? '')}
              options={['HIGH', 'MEDIUM', 'LOW'].map((value) => ({
                value,
                label: value,
              }))}
              style={{ width: 140 }}
            />
          </Space>
          <Card size="small" style={{ marginBottom: 12 }}>
            <Descriptions size="small" column={4}>
              <Descriptions.Item label={t('pages.strategy.total')}>
                {signals.length}
              </Descriptions.Item>
              <Descriptions.Item label="HIGH">
                {countBy('HIGH')}
              </Descriptions.Item>
              <Descriptions.Item label="MEDIUM">
                {countBy('MEDIUM')}
              </Descriptions.Item>
              <Descriptions.Item label="LOW">
                {countBy('LOW')}
              </Descriptions.Item>
            </Descriptions>
          </Card>
          <Card size="small">
            <Table
              size="small"
              rowKey={(row) =>
                `${row.code}-${row.objectKey ?? ''}-${row.amount ?? ''}`
              }
              pagination={false}
              dataSource={filteredSignals}
              locale={{ emptyText: t('pages.strategy.empty') }}
              columns={[
                {
                  title: t('pages.strategy.severity'),
                  dataIndex: 'severity',
                  width: 110,
                  render: (value: string) => (
                    <Tag
                      color={
                        value === 'HIGH'
                          ? 'red'
                          : value === 'MEDIUM'
                            ? 'gold'
                            : 'blue'
                      }
                    >
                      {value}
                    </Tag>
                  ),
                },
                {
                  title: t('pages.strategy.code'),
                  dataIndex: 'code',
                  render: (value: string) =>
                    t(`pages.strategy.signal.${value}`),
                },
                {
                  title: t('pages.strategy.object'),
                  dataIndex: 'objectKey',
                  render: (value: string | null) => value ?? '-',
                },
                {
                  title: t('pages.strategy.amount'),
                  dataIndex: 'amount',
                  render: (value: number | null) =>
                    value === null || value === undefined
                      ? '-'
                      : value.toLocaleString(),
                },
                {
                  title: '',
                  width: 180,
                  render: (_, row) => (
                    <Space size={0}>
                      <Button
                        type="link"
                        size="small"
                        onClick={() => void convert(row)}
                      >
                        {t('pages.strategy.convert')}
                      </Button>
                      <Button
                        type="link"
                        size="small"
                        onClick={() => void convertToScenario(row)}
                      >
                        {t('pages.strategy.convertScenario')}
                      </Button>
                    </Space>
                  ),
                },
              ]}
            />
          </Card>
        </>
      )}
    </PageShell>
  );
}

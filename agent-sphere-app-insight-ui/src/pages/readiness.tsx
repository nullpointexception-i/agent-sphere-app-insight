import { useIntl } from '@umijs/max';
import { Alert, Card, Progress, Space, Table, Tag, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import { getReadiness, type Readiness } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ReadinessPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const { datasetVersionId } = usePeriod();
  const [data, setData] = useState<Readiness | null>(null);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getReadiness(token, datasetVersionId)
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

  return (
    <PageShell
      title={t('pages.readiness.title')}
      description={t('pages.readiness.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.readiness.failed')}
        />
      ) : null}
      {!datasetVersionId ? (
        <Alert type="info" showIcon title={t('common.noDataset')} />
      ) : (
        <Space orientation="vertical" size={16} style={{ width: '100%' }}>
          <Card size="small">
            <Space size={24}>
              <Progress
                type="dashboard"
                percent={data?.score ?? 0}
                size={120}
              />
              <div>
                <Typography.Title level={5}>
                  {t('pages.readiness.score')}
                </Typography.Title>
                <Typography.Text type="secondary">
                  {`${t('pages.trusted.datasetVersion')}: ${data?.datasetVersion ?? '-'}`}
                </Typography.Text>
              </div>
            </Space>
          </Card>
          <Card size="small" title={t('pages.readiness.dimension')}>
            <Table
              size="small"
              rowKey="code"
              pagination={false}
              dataSource={data?.dimensions ?? []}
              columns={[
                {
                  title: t('pages.readiness.dimension'),
                  dataIndex: 'code',
                  render: (value: string) =>
                    t(`pages.readiness.dimension.${value}`),
                },
                {
                  title: t('pages.readiness.status'),
                  dataIndex: 'status',
                  width: 120,
                  render: (value: string) => (
                    <Tag
                      color={
                        value === 'READY'
                          ? 'green'
                          : value === 'PARTIAL'
                            ? 'gold'
                            : 'red'
                      }
                    >
                      {value}
                    </Tag>
                  ),
                },
                { title: t('pages.readiness.detail'), dataIndex: 'detail' },
              ]}
            />
          </Card>
          <Card size="small" title={t('pages.readiness.capability')}>
            <Table
              size="small"
              rowKey="code"
              pagination={false}
              dataSource={data?.capabilities ?? []}
              columns={[
                {
                  title: t('pages.readiness.capability'),
                  dataIndex: 'code',
                  render: (value: string) =>
                    t(`pages.readiness.dimension.${value}`),
                },
                {
                  title: t('pages.readiness.have'),
                  dataIndex: 'have',
                  width: 100,
                },
                {
                  title: t('pages.readiness.need'),
                  dataIndex: 'need',
                  width: 100,
                },
                {
                  title: t('pages.readiness.gate'),
                  dataIndex: 'gate',
                  width: 120,
                  render: (value: string) => (
                    <Tag
                      color={
                        value === 'READY'
                          ? 'green'
                          : value === 'PARTIAL'
                            ? 'gold'
                            : 'red'
                      }
                    >
                      {value}
                    </Tag>
                  ),
                },
              ]}
            />
          </Card>
          <Card size="small" title={t('pages.readiness.gaps')}>
            {data?.gaps?.length ? (
              <Space size={4} wrap>
                {data.gaps.map((gap) => (
                  <Tag key={gap}>{gap}</Tag>
                ))}
              </Space>
            ) : (
              <Typography.Text type="secondary">
                {t('pages.readiness.noGaps')}
              </Typography.Text>
            )}
          </Card>
        </Space>
      )}
    </PageShell>
  );
}

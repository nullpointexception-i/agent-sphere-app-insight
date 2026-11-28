import { useIntl } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import { Alert, Button, Space, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { cancelJob, getJobs, type JobItem } from '@/services/insight';
import { useShell } from '@/shell/context';

const REFRESH_MS = 5000;
const ACTIVE_STATUSES = ['QUEUED', 'RUNNING'];

export default function JobsPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [jobs, setJobs] = useState<JobItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    if (!token) {
      return;
    }
    getJobs(token)
      .then((items: JobItem[]) => {
        setJobs(items);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  };

  useEffect(() => {
    load();
    const timer = window.setInterval(load, REFRESH_MS);
    return () => window.clearInterval(timer);
  }, [token]);

  const columns: TableColumnsType<JobItem> = [
    { title: t('pages.jobs.id'), dataIndex: 'id', width: 80 },
    { title: t('pages.jobs.type'), dataIndex: 'type', width: 180 },
    {
      title: t('pages.jobs.status'),
      dataIndex: 'status',
      width: 130,
      render: (value: string) => (
        <Tag
          color={
            value === 'FAILED'
              ? 'red'
              : value === 'SUCCEEDED'
                ? 'green'
                : 'blue'
          }
        >
          {value}
        </Tag>
      ),
    },
    {
      title: t('pages.jobs.progress'),
      dataIndex: 'progress',
      width: 100,
      render: (value: number | undefined) => `${value ?? 0}%`,
    },
    {
      title: t('pages.jobs.attempts'),
      width: 100,
      render: (_, row) => `${row.attempts ?? 0}/${row.maxAttempts ?? 0}`,
    },
    { title: t('pages.jobs.createdAt'), dataIndex: 'createdAt', width: 200 },
    {
      title: t('pages.jobs.error'),
      dataIndex: 'errorMessage',
      ellipsis: true,
    },
    {
      title: '',
      width: 90,
      render: (_, row) =>
        ACTIVE_STATUSES.includes(row.status) ? (
          <Button
            type="link"
            size="small"
            onClick={() => {
              if (token) {
                cancelJob(token, row.id)
                  .then(load)
                  .catch(() => setFailed(true));
              }
            }}
          >
            {t('pages.jobs.cancel')}
          </Button>
        ) : null,
    },
  ];

  return (
    <PageShell
      title={t('pages.jobs.title')}
      description={t('pages.jobs.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.jobs.loadFailed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }}>
        <Button onClick={load}>{t('pages.jobs.refresh')}</Button>
      </Space>
      <Table
        size="small"
        rowKey="id"
        columns={columns}
        dataSource={jobs}
        pagination={false}
        locale={{ emptyText: t('pages.jobs.empty') }}
      />
    </PageShell>
  );
}

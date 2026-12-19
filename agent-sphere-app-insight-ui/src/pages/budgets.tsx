import { useIntl, useNavigate } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Input,
  InputNumber,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  type BudgetItem,
  createBudget,
  getBudgets,
  updateBudgetStatus,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const NEXT: Record<string, { status: string; labelKey: string }> = {
  DRAFT: { status: 'SUBMITTED', labelKey: 'pages.budgets.submit' },
  SUBMITTED: { status: 'APPROVED', labelKey: 'pages.budgets.approve' },
  APPROVED: { status: 'CLOSED', labelKey: 'pages.budgets.close' },
};

const METRICS = [
  { value: 'SALES_REVENUE', label: 'SALES_REVENUE' },
  { value: 'OPERATING_PROFIT', label: 'OPERATING_PROFIT' },
];

export default function BudgetsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [year, setYear] = useState(new Date().getFullYear());
  const [items, setItems] = useState<BudgetItem[]>([]);
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({
    metricCode: 'SALES_REVENUE',
    department: 'ALL',
    targetValue: 0,
    remark: '',
  });
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  const load = () => {
    if (!token) return;
    getBudgets(token, year, datasetVersionId || undefined)
      .then((data) => {
        setItems(data);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  };

  useEffect(() => {
    load();
  }, [token, year, datasetVersionId]);

  const save = async () => {
    if (!token) return;
    setSaving(true);
    try {
      await createBudget(token, {
        budgetYear: year,
        department: form.department,
        metricCode: form.metricCode,
        targetValue: form.targetValue,
        remark: form.remark || undefined,
      });
      setOpen(false);
      load();
    } catch {
      setFailed(true);
    } finally {
      setSaving(false);
    }
  };

  const advance = async (row: BudgetItem) => {
    const next = NEXT[row.status];
    if (!token || !next) return;
    try {
      await updateBudgetStatus(token, row.id, next.status);
      load();
    } catch {
      setFailed(true);
    }
  };

  return (
    <PageShell
      title={t('menu.budgets')}
      description={t('pages.budgets.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.budgets.failed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }} wrap>
        <InputNumber
          value={year}
          min={2000}
          max={2100}
          onChange={(value) => setYear(value ?? new Date().getFullYear())}
        />
        <Button type="primary" onClick={() => setOpen(true)}>
          {t('pages.budgets.create')}
        </Button>
        <Button onClick={load}>{t('common.refresh')}</Button>
        <Button onClick={() => navigate('/cashflow')}>
          {t('menu.cashflow')}
        </Button>
      </Space>
      <Card size="small">
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={items}
          locale={{ emptyText: t('pages.budgets.empty') }}
          columns={[
            {
              title: t('pages.budgets.year'),
              dataIndex: 'budgetYear',
              width: 100,
            },
            {
              title: t('pages.budgets.department'),
              dataIndex: 'department',
              width: 120,
            },
            {
              title: t('pages.budgets.metric'),
              dataIndex: 'metricCode',
              width: 100,
            },
            {
              title: t('pages.budgets.target'),
              dataIndex: 'targetValue',
              render: (value: number | null) =>
                value === null ? '-' : value.toLocaleString(),
            },
            {
              title: t('pages.budgets.actual'),
              dataIndex: 'actualValue',
              render: (value: number | null) =>
                value === null ? '-' : value.toLocaleString(),
            },
            {
              title: t('pages.budgets.variance'),
              dataIndex: 'variance',
              render: (value: number | null) =>
                value === null ? '-' : value.toLocaleString(),
            },
            {
              title: t('common.status'),
              dataIndex: 'status',
              width: 120,
              render: (value: string) => (
                <Tag color={value === 'APPROVED' ? 'green' : 'blue'}>
                  {value}
                </Tag>
              ),
            },
            {
              title: '',
              width: 120,
              render: (_, row) =>
                NEXT[row.status] ? (
                  <Button
                    type="link"
                    size="small"
                    onClick={() => void advance(row)}
                  >
                    {t(NEXT[row.status].labelKey)}
                  </Button>
                ) : null,
            },
          ]}
        />
      </Card>

      <Modal
        open={open}
        title={t('pages.budgets.create')}
        okText={t('common.save')}
        confirmLoading={saving}
        onOk={() => void save()}
        onCancel={() => setOpen(false)}
      >
        <Space orientation="vertical" style={{ width: '100%' }}>
          <Select
            value={form.metricCode}
            options={METRICS}
            onChange={(value) => setForm({ ...form, metricCode: value })}
            style={{ width: '100%' }}
          />
          <Input
            value={form.department}
            onChange={(event) =>
              setForm({ ...form, department: event.target.value })
            }
            placeholder={t('pages.budgets.department')}
          />
          <InputNumber
            value={form.targetValue}
            style={{ width: '100%' }}
            onChange={(value) => setForm({ ...form, targetValue: value ?? 0 })}
            placeholder={t('pages.budgets.target')}
          />
          <Input
            value={form.remark}
            onChange={(event) =>
              setForm({ ...form, remark: event.target.value })
            }
            placeholder={t('pages.budgets.target')}
          />
        </Space>
      </Modal>
    </PageShell>
  );
}

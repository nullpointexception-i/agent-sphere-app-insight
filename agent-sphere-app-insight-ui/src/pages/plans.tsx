import { useIntl } from '@umijs/max';
import { Alert, Button, Card, Input, Modal, Space, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { createPlan, getPlans, type PlanItem } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function PlansPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<PlanItem[]>([]);
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);
  const [title, setTitle] = useState('');
  const [owner, setOwner] = useState('');
  const [period, setPeriod] = useState('');
  const [target, setTarget] = useState('');
  const [measure, setMeasure] = useState('');
  const [saving, setSaving] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    if (!token) return;
    getPlans(token)
      .then(setItems)
      .catch(() => setFailed(true));
  };

  useEffect(load, [token]);

  const save = async () => {
    if (!token || !title.trim()) return;
    setSaving(true);
    try {
      await createPlan(token, {
        title: title.trim(),
        owner: owner || undefined,
        period: period || undefined,
        target: target || undefined,
        measure: measure || undefined,
      });
      setOpen(false);
      setTitle('');
      setOwner('');
      setPeriod('');
      setTarget('');
      setMeasure('');
      load();
    } catch {
      setFailed(true);
    } finally {
      setSaving(false);
    }
  };

  return (
    <PageShell
      title={t('menu.plans')}
      description={t('pages.plans.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('common.loadFailed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }}>
        <Button type="primary" onClick={() => setOpen(true)}>
          {t('pages.actions.create')}
        </Button>
      </Space>
      <Card size="small">
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={items}
          locale={{ emptyText: t('pages.plans.empty') }}
          columns={[
            { title: t('pages.actions.title'), dataIndex: 'title' },
            { title: t('pages.actions.owner'), dataIndex: 'owner', width: 120 },
            {
              title: t('pages.plans.period'),
              dataIndex: 'period',
              width: 120,
            },
            {
              title: t('common.status'),
              dataIndex: 'status',
              width: 120,
              render: (value: string) => <Tag>{value}</Tag>,
            },
            { title: t('pages.plans.target'), dataIndex: 'target' },
            { title: t('pages.actions.measure'), dataIndex: 'measure' },
          ]}
        />
      </Card>
      <Modal
        open={open}
        title={t('pages.actions.create')}
        okText={t('common.save')}
        confirmLoading={saving}
        onOk={() => void save()}
        onCancel={() => setOpen(false)}
      >
        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
          <Input
            value={title}
            onChange={(event) => setTitle(event.target.value)}
            placeholder={t('pages.actions.title')}
          />
          <Input
            value={owner}
            onChange={(event) => setOwner(event.target.value)}
            placeholder={t('pages.actions.owner')}
          />
          <Input
            value={period}
            onChange={(event) => setPeriod(event.target.value)}
            placeholder={t('pages.plans.period')}
          />
          <Input
            value={target}
            onChange={(event) => setTarget(event.target.value)}
            placeholder={t('pages.plans.target')}
          />
          <Input
            value={measure}
            onChange={(event) => setMeasure(event.target.value)}
            placeholder={t('pages.actions.measure')}
          />
        </Space>
      </Modal>
    </PageShell>
  );
}

import { useIntl } from '@umijs/max';
import { Alert, Button, Card, Input, Modal, Space, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  convertProposalToPlan,
  createProposal,
  getProposals,
  type ProposalItem,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ProposalsPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<ProposalItem[]>([]);
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);
  const [title, setTitle] = useState('');
  const [owner, setOwner] = useState('');
  const [summary, setSummary] = useState('');
  const [saving, setSaving] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    if (!token) return;
    getProposals(token)
      .then(setItems)
      .catch(() => setFailed(true));
  };

  useEffect(load, [token]);

  const toPlan = async (id: number) => {
    if (!token) return;
    try {
      await convertProposalToPlan(token, id);
      load();
    } catch {
      setFailed(true);
    }
  };

  const save = async () => {
    if (!token || !title.trim()) return;
    setSaving(true);
    try {
      await createProposal(token, {
        title: title.trim(),
        owner: owner || undefined,
        summary: summary || undefined,
      });
      setOpen(false);
      setTitle('');
      setOwner('');
      setSummary('');
      load();
    } catch {
      setFailed(true);
    } finally {
      setSaving(false);
    }
  };

  return (
    <PageShell
      title={t('menu.proposals')}
      description={t('pages.proposals.description')}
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
          locale={{ emptyText: t('pages.proposals.empty') }}
          columns={[
            { title: t('pages.proposals.source'), dataIndex: 'title' },
            { title: t('pages.actions.owner'), dataIndex: 'owner', width: 120 },
            {
              title: t('common.status'),
              dataIndex: 'status',
              width: 120,
              render: (value: string) => <Tag>{value}</Tag>,
            },
            {
              title: t('pages.actions.dueDate'),
              dataIndex: 'dueDate',
              width: 130,
            },
            {
              title: t('pages.proposals.plan'),
              dataIndex: 'planId',
              width: 110,
              render: (value: number | null) => value ?? '-',
            },
            {
              title: '',
              width: 130,
              render: (_, row) =>
                row.planId ? null : (
                  <Button
                    type="link"
                    size="small"
                    onClick={() => void toPlan(row.id)}
                  >
                    {t('pages.proposals.toPlan')}
                  </Button>
                ),
            },
            {
              title: t('common.createdAt'),
              dataIndex: 'createdAt',
              width: 180,
            },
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
            value={summary}
            onChange={(event) => setSummary(event.target.value)}
            placeholder={t('pages.actions.measure')}
          />
        </Space>
      </Modal>
    </PageShell>
  );
}

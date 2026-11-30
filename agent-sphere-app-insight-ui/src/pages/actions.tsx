import { useIntl, useNavigate } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Card,
  Input,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  type ActionItem,
  createAction,
  createActionsFromNotes,
  type FindingItem,
  getActions,
  getFindings,
  getPlans,
  type PlanItem,
  updateActionStatus,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const NEXT_STATUS: Record<string, { status: string; labelKey: string }> = {
  OPEN: { status: 'IN_PROGRESS', labelKey: 'pages.actions.start' },
  IN_PROGRESS: { status: 'PENDING_REVIEW', labelKey: 'pages.actions.submit' },
  PENDING_REVIEW: { status: 'CLOSED', labelKey: 'pages.actions.close' },
  CLOSED: { status: 'REOPENED', labelKey: 'pages.actions.reopen' },
};

export default function ActionsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<ActionItem[]>([]);
  const [findings, setFindings] = useState<FindingItem[]>([]);
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({
    title: '',
    owner: '',
    dueDate: '',
    measure: '',
    findingId: undefined as number | undefined,
    planId: undefined as number | undefined,
  });
  const [plans, setPlans] = useState<PlanItem[]>([]);
  const [notesOpen, setNotesOpen] = useState(false);
  const [notes, setNotes] = useState('');
  const [notesSaving, setNotesSaving] = useState(false);
  const [notesMessage, setNotesMessage] = useState<string | null>(null);
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    if (!token) return;
    getActions(token)
      .then((data) => {
        setItems(data);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  };

  useEffect(() => {
    load();
    getPlans(token)
      .then(setPlans)
      .catch(() => setPlans([]));
    const raw = localStorage.getItem('insight.datasetVersionId');
    const versionId = raw ? Number(raw) : 0;
    if (token && versionId > 0) {
      getFindings(token, versionId)
        .then(setFindings)
        .catch(() => setFindings([]));
    }
  }, [token]);

  const importNotes = async () => {
    if (!token || !notes.trim()) return;
    setNotesSaving(true);
    try {
      const created = await createActionsFromNotes(token, {
        notes: notes.trim(),
        datasetVersionId:
          Number(localStorage.getItem('insight.datasetVersionId')) || undefined,
      });
      setNotesOpen(false);
      setNotes('');
      setNotesMessage(
        intl.formatMessage(
          { id: 'pages.actions.notesImported' },
          { count: created.length },
        ),
      );
      load();
    } catch {
      setFailed(true);
    } finally {
      setNotesSaving(false);
    }
  };

  const save = async () => {
    if (!token || !form.title.trim()) return;
    setSaving(true);
    try {
      await createAction(token, {
        title: form.title,
        owner: form.owner || undefined,
        dueDate: form.dueDate || undefined,
        measure: form.measure || undefined,
        findingId: form.findingId,
        planId: form.planId,
        datasetVersionId:
          Number(localStorage.getItem('insight.datasetVersionId')) || undefined,
      });
      setOpen(false);
      setForm({
        title: '',
        owner: '',
        dueDate: '',
        measure: '',
        findingId: undefined,
        planId: undefined,
      });
      load();
    } catch {
      setFailed(true);
    } finally {
      setSaving(false);
    }
  };

  const advance = async (row: ActionItem) => {
    const next = NEXT_STATUS[row.status];
    if (!token || !next) return;
    try {
      await updateActionStatus(token, row.id, next.status);
      load();
    } catch {
      setFailed(true);
    }
  };

  const columns: TableColumnsType<ActionItem> = [
    { title: t('pages.actions.title'), dataIndex: 'title' },
    {
      title: t('pages.actions.plan'),
      dataIndex: 'planId',
      width: 110,
      render: (value: number | null) => value ?? '-',
    },
    { title: t('pages.actions.owner'), dataIndex: 'owner', width: 120 },
    { title: t('pages.actions.dueDate'), dataIndex: 'dueDate', width: 130 },
    {
      title: t('pages.actions.status'),
      dataIndex: 'status',
      width: 140,
      render: (value: string) => (
        <Tag
          color={
            value === 'CLOSED' ? 'green' : value === 'OPEN' ? 'gold' : 'blue'
          }
        >
          {value}
        </Tag>
      ),
    },
    {
      title: t('pages.actions.decision'),
      dataIndex: 'decisionStatus',
      width: 120,
      render: (value: string | null | undefined) => (
        <Tag>{value ?? 'DRAFT'}</Tag>
      ),
    },
    {
      title: t('pages.actions.execution'),
      dataIndex: 'executionStatus',
      width: 150,
      render: (value: string | null | undefined) => (
        <Tag>{value ?? 'NOT_STARTED'}</Tag>
      ),
    },
    {
      title: t('pages.actions.effect'),
      dataIndex: 'effectStatus',
      width: 130,
      render: (value: string | null | undefined) => (
        <Tag>{value ?? 'UNVERIFIED'}</Tag>
      ),
    },
    { title: t('pages.actions.measure'), dataIndex: 'measure', ellipsis: true },
    {
      title: '',
      width: 120,
      render: (_, row) =>
        NEXT_STATUS[row.status] ? (
          <Button type="link" size="small" onClick={() => void advance(row)}>
            {t(NEXT_STATUS[row.status].labelKey)}
          </Button>
        ) : null,
    },
  ];

  return (
    <PageShell
      title={t('menu.actions')}
      description={t('pages.actions.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.actions.failed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }} wrap>
        <Button type="primary" onClick={() => setOpen(true)}>
          {t('pages.actions.create')}
        </Button>
        <Button onClick={load}>{t('pages.actions.refresh')}</Button>
        <Button onClick={() => setNotesOpen(true)}>
          {t('pages.actions.fromNotes')}
        </Button>
        {notesMessage ? (
          <Typography.Text type="secondary">{notesMessage}</Typography.Text>
        ) : null}
        <Button onClick={() => navigate('/plans')}>{t('menu.plans')}</Button>
        <Button onClick={() => navigate('/reviews')}>
          {t('menu.reviews')}
        </Button>
      </Space>
      <Card size="small">
        <Table
          size="small"
          rowKey="id"
          columns={columns}
          dataSource={items}
          pagination={false}
          locale={{ emptyText: t('pages.actions.empty') }}
        />
      </Card>

      <Modal
        open={open}
        title={t('pages.actions.create')}
        okText={t('pages.actions.save')}
        confirmLoading={saving}
        onOk={() => void save()}
        onCancel={() => setOpen(false)}
      >
        <Space orientation="vertical" style={{ width: '100%' }}>
          <Input
            value={form.title}
            onChange={(event) =>
              setForm({ ...form, title: event.target.value })
            }
            placeholder={t('pages.actions.title')}
          />
          <Select
            allowClear
            value={form.findingId}
            options={findings
              .filter((item) => item.id)
              .map((item) => ({
                value: item.id as number,
                label: `${item.ruleId} · ${item.objectKey}`,
              }))}
            onChange={(value) => setForm({ ...form, findingId: value })}
            placeholder={t('pages.actions.finding')}
            style={{ width: '100%' }}
          />
          <Select
            allowClear
            value={form.planId}
            options={plans.map((item) => ({
              value: item.id,
              label: item.title,
            }))}
            onChange={(value) => setForm({ ...form, planId: value })}
            placeholder={t('pages.actions.plan')}
            style={{ width: '100%' }}
            showSearch
            optionFilterProp="label"
          />
          <Input
            value={form.owner}
            onChange={(event) =>
              setForm({ ...form, owner: event.target.value })
            }
            placeholder={t('pages.actions.owner')}
          />
          <Input
            value={form.dueDate}
            onChange={(event) =>
              setForm({ ...form, dueDate: event.target.value })
            }
            placeholder={t('pages.actions.dueDateHint')}
          />
          <Input.TextArea
            value={form.measure}
            onChange={(event) =>
              setForm({ ...form, measure: event.target.value })
            }
            placeholder={t('pages.actions.measure')}
            rows={3}
          />
        </Space>
      </Modal>
      <Modal
        open={notesOpen}
        title={t('pages.actions.fromNotes')}
        okText={t('common.save')}
        confirmLoading={notesSaving}
        onOk={() => void importNotes()}
        onCancel={() => setNotesOpen(false)}
      >
        <Input.TextArea
          rows={8}
          value={notes}
          onChange={(event) => setNotes(event.target.value)}
          placeholder={t('pages.actions.notesPlaceholder')}
        />
      </Modal>
    </PageShell>
  );
}

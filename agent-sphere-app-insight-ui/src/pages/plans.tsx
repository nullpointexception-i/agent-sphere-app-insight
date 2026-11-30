import { useIntl } from '@umijs/max';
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
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import {
  createPlan,
  type FindingItem,
  getFindings,
  getPlans,
  getPlanVersions,
  type PlanItem,
  type PlanVersionItem,
  submitPlanFeedback,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function PlansPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const { period: currentPeriod, datasetVersionId } = usePeriod();
  const [items, setItems] = useState<PlanItem[]>([]);
  const [findings, setFindings] = useState<FindingItem[]>([]);
  const [findingId, setFindingId] = useState<number | undefined>();
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);
  const [title, setTitle] = useState('');
  const [owner, setOwner] = useState('');
  const [period, setPeriod] = useState('');
  const [target, setTarget] = useState('');
  const [measure, setMeasure] = useState('');
  const [saving, setSaving] = useState(false);
  const [feedback, setFeedback] = useState<PlanItem | null>(null);
  const [actual, setActual] = useState('');
  const [note, setNote] = useState('');
  const [feedbackSaving, setFeedbackSaving] = useState(false);
  const [versionPlan, setVersionPlan] = useState<PlanItem | null>(null);
  const [versions, setVersions] = useState<PlanVersionItem[]>([]);
  const [rollOpen, setRollOpen] = useState(false);
  const [rollTitle, setRollTitle] = useState('');
  const [rollTarget, setRollTarget] = useState('');
  const [rollMeasure, setRollMeasure] = useState('');
  const [rolling, setRolling] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    if (!token) return;
    getPlans(token)
      .then(setItems)
      .catch(() => setFailed(true));
  };

  useEffect(load, [token]);

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getFindings(token, datasetVersionId)
      .then((data) => {
        if (active) setFindings(data);
      })
      .catch(() => {
        if (active) setFindings([]);
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId]);

  const save = async () => {
    if (!token || !title.trim()) return;
    setSaving(true);
    try {
      await createPlan(token, {
        title: title.trim(),
        findingId,
        owner: owner || undefined,
        period: period || undefined,
        target: target || undefined,
        measure: measure || undefined,
      });
      setOpen(false);
      setTitle('');
      setFindingId(undefined);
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

  const openFeedback = (record: PlanItem) => {
    setFeedback(record);
    setActual(record.actual ?? '');
    setNote(record.feedbackNote ?? '');
  };

  const saveFeedback = async () => {
    if (!token || !feedback || !actual.trim()) return;
    setFeedbackSaving(true);
    try {
      await submitPlanFeedback(token, feedback.id, {
        actual: actual.trim(),
        note: note || undefined,
      });
      setFeedback(null);
      setActual('');
      setNote('');
      load();
    } catch {
      setFailed(true);
    } finally {
      setFeedbackSaving(false);
    }
  };

  const generateRolling = async () => {
    if (!token || !rollTitle.trim()) return;
    setRolling(true);
    try {
      const base = currentPeriod || new Date().toISOString().slice(0, 7);
      const [year, month] = base.split('-').map(Number);
      for (let index = 0; index < 3; index += 1) {
        const date = new Date(year, month - 1 + index, 1);
        const next = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
        await createPlan(token, {
          title: rollTitle.trim(),
          period: next,
          target: rollTarget || undefined,
          measure: rollMeasure || undefined,
        });
      }
      setRollOpen(false);
      setRollTitle('');
      setRollTarget('');
      setRollMeasure('');
      load();
    } catch {
      setFailed(true);
    } finally {
      setRolling(false);
    }
  };

  const openVersions = (record: PlanItem) => {
    setVersionPlan(record);
    setVersions([]);
    if (!token) return;
    getPlanVersions(token, record.id)
      .then(setVersions)
      .catch(() => setVersions([]));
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
        <Button onClick={() => setRollOpen(true)}>
          {t('pages.plans.rolling')}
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
            {
              title: t('pages.plans.finding'),
              dataIndex: 'findingId',
              width: 110,
              render: (value: number | null) => value ?? '-',
            },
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
            { title: t('pages.plans.actual'), dataIndex: 'actual' },
            {
              title: t('common.action'),
              key: 'feedback',
              width: 180,
              render: (_: unknown, record: PlanItem) => (
                <Space size={0}>
                  <Button
                    size="small"
                    type="link"
                    onClick={() => openVersions(record)}
                  >
                    {t('pages.plans.versions')}
                  </Button>
                  <Button
                    size="small"
                    type="link"
                    onClick={() => openFeedback(record)}
                  >
                    {t('pages.plans.feedback')}
                  </Button>
                </Space>
              ),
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
          <Select
            allowClear
            value={findingId}
            onChange={setFindingId}
            placeholder={t('pages.plans.finding')}
            options={findings
              .filter((item) => item.id != null)
              .map((item) => ({
                value: Number(item.id),
                label: `${item.ruleId} · ${item.objectKey}`,
              }))}
            showSearch
            optionFilterProp="label"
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
      <Modal
        open={Boolean(feedback)}
        title={t('pages.plans.feedback')}
        okText={t('common.save')}
        confirmLoading={feedbackSaving}
        onOk={() => void saveFeedback()}
        onCancel={() => setFeedback(null)}
      >
        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
          <Input
            value={actual}
            onChange={(event) => setActual(event.target.value)}
            placeholder={t('pages.plans.actual')}
          />
          <Input.TextArea
            value={note}
            onChange={(event) => setNote(event.target.value)}
            placeholder={t('pages.plans.feedbackNote')}
            rows={3}
          />
        </Space>
      </Modal>
      <Modal
        open={Boolean(versionPlan)}
        title={`${t('pages.plans.versions')} · ${versionPlan?.title ?? ''}`}
        footer={null}
        width={520}
        onCancel={() => setVersionPlan(null)}
      >
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={versions}
          locale={{ emptyText: t('pages.plans.versionEmpty') }}
          columns={[
            {
              title: t('common.version'),
              dataIndex: 'version',
              width: 90,
              render: (value: number) => `v${value}`,
            },
            {
              title: t('pages.actions.owner'),
              dataIndex: 'createdByName',
              render: (value: string | null) => value ?? '-',
            },
            { title: t('common.createdAt'), dataIndex: 'createdAt' },
          ]}
        />
      </Modal>
      <Modal
        open={rollOpen}
        title={t('pages.plans.rolling')}
        okText={t('common.save')}
        confirmLoading={rolling}
        onOk={() => void generateRolling()}
        onCancel={() => setRollOpen(false)}
      >
        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
          <Input
            value={rollTitle}
            onChange={(event) => setRollTitle(event.target.value)}
            placeholder={t('pages.actions.title')}
          />
          <Input
            value={rollTarget}
            onChange={(event) => setRollTarget(event.target.value)}
            placeholder={t('pages.plans.target')}
          />
          <Input
            value={rollMeasure}
            onChange={(event) => setRollMeasure(event.target.value)}
            placeholder={t('pages.actions.measure')}
          />
        </Space>
      </Modal>
    </PageShell>
  );
}

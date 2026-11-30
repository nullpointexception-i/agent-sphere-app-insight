import { useIntl, useNavigate } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  Drawer,
  Input,
  Modal,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  createMethod,
  getMethods,
  getMethodVersions,
  type MethodItem,
  type MethodRun,
  type MethodVersionItem,
  publishMethod,
  runMethod,
  seedMethods,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const DATASET_VERSION_KEY = 'insight.datasetVersionId';

export default function SkillsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<MethodItem[]>([]);
  const [keyword, setKeyword] = useState('');
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({
    name: '',
    category: '',
    steps: '',
    applicableScope: '',
    evidenceRequirements: '',
    problem: '',
    dataScope: '',
    output: '',
    humanReview: '',
  });
  const [detail, setDetail] = useState<MethodItem | null>(null);
  const [versions, setVersions] = useState<MethodVersionItem[]>([]);
  const [run, setRun] = useState<MethodRun | null>(null);
  const [runOpen, setRunOpen] = useState(false);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const t = (id: string) => intl.formatMessage({ id });

  const load = (search = keyword) => {
    if (!token) return;
    getMethods(token, search || undefined)
      .then((data) => {
        setItems(data);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  };

  useEffect(() => {
    load('');
  }, [token]);

  const save = async () => {
    if (!token || !form.name.trim()) return;
    setSaving(true);
    try {
      await createMethod(token, {
        name: form.name,
        category: form.category || undefined,
        steps: form.steps
          .split('\n')
          .map((step) => step.trim())
          .filter(Boolean),
        applicableScope: form.applicableScope || undefined,
        evidenceRequirements: form.evidenceRequirements || undefined,
        problem: form.problem || undefined,
        dataScope: form.dataScope || undefined,
        output: form.output || undefined,
        humanReview: form.humanReview || undefined,
      });
      setOpen(false);
      setForm({
        name: '',
        category: '',
        steps: '',
        applicableScope: '',
        evidenceRequirements: '',
        problem: '',
        dataScope: '',
        output: '',
        humanReview: '',
      });
      load();
    } catch {
      setFailed(true);
    } finally {
      setSaving(false);
    }
  };

  const publish = async (id: number) => {
    if (!token) return;
    try {
      await publishMethod(token, id);
      load();
    } catch {
      setFailed(true);
    }
  };

  const runNow = async (row: MethodItem) => {
    const versionId = Number(localStorage.getItem(DATASET_VERSION_KEY) ?? 0);
    if (!token || !versionId) {
      setFailed(true);
      return;
    }
    try {
      setRun(await runMethod(token, row.id, versionId));
      setRunOpen(true);
    } catch {
      setFailed(true);
    }
  };

  const openDetail = (row: MethodItem) => {
    setDetail(row);
    setVersions([]);
    if (!token) return;
    getMethodVersions(token, row.id)
      .then(setVersions)
      .catch(() => setVersions([]));
  };

  const seed = async () => {
    if (!token) return;
    try {
      const created = await seedMethods(token);
      setStatusMessage(
        intl.formatMessage({ id: 'pages.skills.seeded' }, { count: created }),
      );
      load();
    } catch {
      setFailed(true);
    }
  };

  const exportSkills = () => {
    if (!items.length) return;
    const payload = items.map((item) => ({
      id: item.id,
      name: item.name,
      category: item.category,
      status: item.status,
      version: item.version,
      scope: item.applicableScope,
      evidence: item.evidenceRequirements,
      steps: item.steps ?? [],
    }));
    const blob = new Blob([JSON.stringify(payload, null, 2)], {
      type: 'application/json;charset=utf-8',
    });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'analysis-skills.json';
    link.click();
    URL.revokeObjectURL(url);
  };

  const applyToAsk = (row: MethodItem) => {
    const question = `${row.name}：${(row.steps ?? []).join('；')}`;
    localStorage.setItem('insight.pendingQuestion', question);
    navigate('/ask');
  };

  const columns: TableColumnsType<MethodItem> = [
    { title: t('pages.skills.name'), dataIndex: 'name' },
    { title: t('pages.skills.category'), dataIndex: 'category', width: 120 },
    {
      title: t('common.version'),
      dataIndex: 'version',
      width: 90,
    },
    {
      title: t('common.status'),
      dataIndex: 'status',
      width: 120,
      render: (value: string) => (
        <Tag color={value === 'PUBLISHED' ? 'green' : 'gold'}>{value}</Tag>
      ),
    },
    { title: t('pages.skills.scope'), dataIndex: 'applicableScope' },
    {
      title: '',
      width: 230,
      render: (_, row) => (
        <Space size={0}>
          <Button type="link" size="small" onClick={() => openDetail(row)}>
            {t('pages.skills.detail')}
          </Button>
          <Button type="link" size="small" onClick={() => void runNow(row)}>
            {t('pages.skills.run')}
          </Button>
          <Button type="link" size="small" onClick={() => applyToAsk(row)}>
            {t('pages.skills.applyToAsk')}
          </Button>
          {row.status !== 'PUBLISHED' ? (
            <Button
              type="link"
              size="small"
              onClick={() => void publish(row.id)}
            >
              {t('pages.skills.publish')}
            </Button>
          ) : null}
        </Space>
      ),
    },
  ];

  return (
    <PageShell
      title={t('pages.skills.title')}
      description={t('pages.skills.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.skills.failed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }} wrap>
        <Input.Search
          allowClear
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          onSearch={(value) => load(value)}
          placeholder={t('pages.skills.search')}
          style={{ width: 280 }}
        />
        <Button type="primary" onClick={() => setOpen(true)}>
          {t('pages.skills.create')}
        </Button>
        <Button onClick={exportSkills} disabled={!items.length}>
          {t('pages.skills.export')}
        </Button>
        <Button onClick={() => void seed()}>{t('pages.skills.seed')}</Button>
        {statusMessage ? (
          <Typography.Text type="secondary">{statusMessage}</Typography.Text>
        ) : null}
      </Space>
      <Card size="small">
        <Table
          size="small"
          rowKey="id"
          columns={columns}
          dataSource={items}
          pagination={false}
          locale={{ emptyText: t('pages.skills.empty') }}
        />
      </Card>

      <Modal
        open={open}
        title={t('pages.skills.create')}
        okText={t('common.save')}
        confirmLoading={saving}
        onOk={() => void save()}
        onCancel={() => setOpen(false)}
      >
        <Space orientation="vertical" style={{ width: '100%' }}>
          <Input
            value={form.name}
            onChange={(event) => setForm({ ...form, name: event.target.value })}
            placeholder={t('pages.skills.name')}
          />
          <Input
            value={form.category}
            onChange={(event) =>
              setForm({ ...form, category: event.target.value })
            }
            placeholder={t('pages.skills.category')}
          />
          <Input.TextArea
            rows={4}
            value={form.steps}
            onChange={(event) =>
              setForm({ ...form, steps: event.target.value })
            }
            placeholder={t('pages.skills.steps')}
          />
          <Input
            value={form.applicableScope}
            onChange={(event) =>
              setForm({ ...form, applicableScope: event.target.value })
            }
            placeholder={t('pages.skills.scope')}
          />
          <Input
            value={form.evidenceRequirements}
            onChange={(event) =>
              setForm({ ...form, evidenceRequirements: event.target.value })
            }
            placeholder={t('pages.skills.evidence')}
          />
          <Input
            value={form.problem}
            onChange={(event) =>
              setForm({ ...form, problem: event.target.value })
            }
            placeholder={t('pages.skills.problem')}
          />
          <Input
            value={form.dataScope}
            onChange={(event) =>
              setForm({ ...form, dataScope: event.target.value })
            }
            placeholder={t('pages.skills.dataScope')}
          />
          <Input
            value={form.output}
            onChange={(event) =>
              setForm({ ...form, output: event.target.value })
            }
            placeholder={t('pages.skills.output')}
          />
          <Input
            value={form.humanReview}
            onChange={(event) =>
              setForm({ ...form, humanReview: event.target.value })
            }
            placeholder={t('pages.skills.humanReview')}
          />
        </Space>
      </Modal>

      <Modal
        open={runOpen}
        title={t('pages.skills.runTitle')}
        footer={null}
        width={560}
        onCancel={() => setRunOpen(false)}
      >
        {run ? (
          <Space orientation="vertical" style={{ width: '100%' }}>
            <Typography.Text
              strong
            >{`${run.methodName} v${run.methodVersion}`}</Typography.Text>
            <Table
              size="small"
              rowKey="index"
              pagination={false}
              dataSource={run.steps}
              columns={[
                {
                  title: t('pages.skills.step'),
                  dataIndex: 'title',
                },
                {
                  title: t('pages.skills.stepStatus'),
                  dataIndex: 'status',
                  width: 100,
                  render: (value: string) => (
                    <Tag color={value === 'READY' ? 'green' : 'gold'}>
                      {value}
                    </Tag>
                  ),
                },
                {
                  title: t('pages.skills.gaps'),
                  dataIndex: 'note',
                  render: (value: string | null) => value ?? '-',
                },
              ]}
            />
            <Typography.Text type="secondary">
              {run.gaps.length
                ? `${t('pages.skills.gaps')}: ${run.gaps.join(', ')}`
                : t('pages.skills.noGaps')}
            </Typography.Text>
          </Space>
        ) : null}
      </Modal>

      <Drawer
        open={Boolean(detail)}
        width={560}
        title={detail?.name}
        onClose={() => setDetail(null)}
      >
        {detail ? (
          <Descriptions column={1} size="small">
            <Descriptions.Item label={t('pages.skills.category')}>
              {detail.category ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('common.version')}>
              {`v${detail.version}`}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.reviewedBy')}>
              {detail.reviewedBy ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.reviewedAt')}>
              {detail.reviewedAt ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.problem')}>
              {detail.problem ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.dataScope')}>
              {detail.dataScope ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.steps')}>
              <ol style={{ margin: 0, paddingLeft: 18 }}>
                {(detail.steps ?? []).map((step) => (
                  <li key={step}>{step}</li>
                ))}
              </ol>
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.evidence')}>
              {detail.evidenceRequirements ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.output')}>
              {detail.output ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.humanReview')}>
              {detail.humanReview ?? '-'}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.skills.versionHistory')}>
              <Table
                size="small"
                rowKey="id"
                pagination={false}
                dataSource={versions}
                locale={{ emptyText: t('pages.skills.versionEmpty') }}
                columns={[
                  {
                    title: t('common.version'),
                    dataIndex: 'version',
                    width: 90,
                    render: (value: number) => `v${value}`,
                  },
                  {
                    title: t('pages.skills.reviewedBy'),
                    dataIndex: 'createdByName',
                    render: (value: string | null) => value ?? '-',
                  },
                  {
                    title: t('pages.skills.reviewedAt'),
                    dataIndex: 'createdAt',
                  },
                ]}
              />
            </Descriptions.Item>
          </Descriptions>
        ) : null}
      </Drawer>
    </PageShell>
  );
}

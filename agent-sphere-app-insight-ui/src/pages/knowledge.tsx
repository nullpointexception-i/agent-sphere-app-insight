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
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  createKnowledge,
  getKnowledge,
  getKnowledgeFavorites,
  getKnowledgeUsage,
  type KnowledgeItem,
  type KnowledgeUsageItem,
  publishKnowledge,
  recordKnowledgeUsage,
  toggleKnowledgeFavorite,
  updateKnowledgeStatus,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function KnowledgePage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<KnowledgeItem[]>([]);
  const [keyword, setKeyword] = useState('');
  const [category, setCategory] = useState('');
  const [status, setStatus] = useState('');
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({ title: '', summary: '', content: '' });
  const [failed, setFailed] = useState(false);
  const [selected, setSelected] = useState<KnowledgeItem | null>(null);
  const [favoriteIds, setFavoriteIds] = useState<number[]>([]);
  const [favoritesOnly, setFavoritesOnly] = useState(false);
  const [usage, setUsage] = useState<KnowledgeUsageItem[]>([]);
  const t = (id: string) => intl.formatMessage({ id });

  const load = (search = keyword, cat = category, sta = status) => {
    if (!token) return;
    getKnowledge(token, search || undefined, cat || undefined, sta || undefined)
      .then((data) => {
        setItems(data);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  };

  useEffect(() => {
    load('');
  }, [token]);

  useEffect(() => {
    if (!token) return;
    getKnowledgeFavorites(token)
      .then(setFavoriteIds)
      .catch(() => setFavoriteIds([]));
  }, [token]);

  const toggleFavorite = async (id: number) => {
    if (!token) return;
    try {
      const favorited = await toggleKnowledgeFavorite(token, id);
      setFavoriteIds((current) =>
        favorited
          ? [...current.filter((item) => item !== id), id]
          : current.filter((item) => item !== id),
      );
    } catch {
      setFailed(true);
    }
  };

  const save = async () => {
    if (!token || !form.title.trim()) return;
    setSaving(true);
    try {
      await createKnowledge(token, form);
      setOpen(false);
      setForm({ title: '', summary: '', content: '' });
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
      await publishKnowledge(token, id);
      load();
    } catch {
      setFailed(true);
    }
  };

  const archive = async (id: number) => {
    if (!token) return;
    try {
      await updateKnowledgeStatus(token, id, 'ARCHIVED');
      load();
    } catch {
      setFailed(true);
    }
  };

  const submitReview = async (id: number) => {
    if (!token) return;
    try {
      await updateKnowledgeStatus(token, id, 'PENDING_REVIEW');
      load();
    } catch {
      setFailed(true);
    }
  };

  const ask = (row: KnowledgeItem) => {
    if (token) {
      recordKnowledgeUsage(token, row.id, 'ASK').catch(() => undefined);
    }
    const question = [row.title, row.summary, row.content]
      .filter(Boolean)
      .join('：');
    localStorage.setItem('insight.pendingQuestion', question);
    navigate('/ask');
  };

  const openDetail = (row: KnowledgeItem) => {
    setSelected(row);
    setUsage([]);
    if (!token) return;
    getKnowledgeUsage(token, row.id)
      .then(setUsage)
      .catch(() => setUsage([]));
  };

  const columns: TableColumnsType<KnowledgeItem> = [
    { title: t('pages.knowledge.title'), dataIndex: 'title' },
    { title: t('pages.knowledge.category'), dataIndex: 'category', width: 120 },
    { title: t('pages.knowledge.owner'), dataIndex: 'ownerName', width: 140 },
    {
      title: t('common.version'),
      dataIndex: 'version',
      width: 90,
      render: (value: number | null) => (value == null ? '-' : `v${value}`),
    },
    {
      title: t('pages.knowledge.status'),
      dataIndex: 'status',
      width: 120,
      render: (value: string) => (
        <Tag color={value === 'PUBLISHED' ? 'green' : 'gold'}>{value}</Tag>
      ),
    },
    {
      title: '',
      width: 300,
      render: (_, row) => (
        <Space size={0}>
          <Button
            type="link"
            size="small"
            onClick={() => void toggleFavorite(row.id)}
          >
            {favoriteIds.includes(row.id)
              ? t('pages.knowledge.unfavorite')
              : t('pages.knowledge.favorite')}
          </Button>
          <Button type="link" size="small" onClick={() => openDetail(row)}>
            {t('pages.reports.view')}
          </Button>
          <Button type="link" size="small" onClick={() => ask(row)}>
            {t('pages.knowledge.ask')}
          </Button>
          {row.status === 'DRAFT' ? (
            <Button
              type="link"
              size="small"
              onClick={() => void submitReview(row.id)}
            >
              {t('pages.knowledge.submitReview')}
            </Button>
          ) : null}
          {row.status === 'PENDING_REVIEW' ? (
            <Button
              type="link"
              size="small"
              onClick={() => void publish(row.id)}
            >
              {t('pages.knowledge.publish')}
            </Button>
          ) : null}
          {row.status === 'PUBLISHED' ? (
            <Button
              type="link"
              size="small"
              onClick={() => void archive(row.id)}
            >
              {t('pages.knowledge.archive')}
            </Button>
          ) : null}
        </Space>
      ),
    },
  ];

  return (
    <PageShell
      title={t('menu.knowledge')}
      description={t('pages.knowledge.description')}
    >
      {failed ? (
        <Alert type="warning" showIcon title={t('pages.knowledge.failed')} />
      ) : null}
      <Space style={{ marginBottom: 12 }}>
        <Input.Search
          allowClear
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          onSearch={(value) => load(value, category, status)}
          placeholder={t('pages.knowledge.search')}
          style={{ width: 320 }}
        />
        <Select
          allowClear
          value={category || undefined}
          placeholder={t('pages.knowledge.category')}
          onChange={(value) => {
            setCategory(value ?? '');
            load(keyword, value ?? '', status);
          }}
          options={[
            { value: '经营经验', label: '经营经验' },
            { value: '指标口径', label: '指标口径' },
            { value: '制度与模板', label: '制度与模板' },
            { value: '分析方法', label: '分析方法' },
          ]}
          style={{ width: 150 }}
        />
        <Select
          allowClear
          value={status || undefined}
          placeholder={t('common.status')}
          onChange={(value) => {
            setStatus(value ?? '');
            load(keyword, category, value ?? '');
          }}
          options={[
            { value: 'DRAFT', label: 'DRAFT' },
            { value: 'PENDING_REVIEW', label: 'PENDING_REVIEW' },
            { value: 'PUBLISHED', label: 'PUBLISHED' },
            { value: 'ARCHIVED', label: 'ARCHIVED' },
          ]}
          style={{ width: 140 }}
        />
        <Button type="primary" onClick={() => setOpen(true)}>
          {t('pages.knowledge.create')}
        </Button>
        <Space size={6}>
          <Switch checked={favoritesOnly} onChange={setFavoritesOnly} />
          <Typography.Text>
            {t('pages.knowledge.favoritesOnly')}
          </Typography.Text>
        </Space>
      </Space>
      <Card size="small">
        <Table
          size="small"
          rowKey="id"
          columns={columns}
          dataSource={
            favoritesOnly
              ? items.filter((item) => favoriteIds.includes(item.id))
              : items
          }
          pagination={false}
          locale={{ emptyText: t('pages.knowledge.empty') }}
        />
      </Card>

      <Modal
        open={open}
        title={t('pages.knowledge.create')}
        okText={t('pages.knowledge.save')}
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
            placeholder={t('pages.knowledge.title')}
          />
          <Input
            value={form.summary}
            onChange={(event) =>
              setForm({ ...form, summary: event.target.value })
            }
            placeholder={t('pages.knowledge.summary')}
          />
          <Input.TextArea
            rows={4}
            value={form.content}
            onChange={(event) =>
              setForm({ ...form, content: event.target.value })
            }
            placeholder={t('pages.knowledge.content')}
          />
        </Space>
      </Modal>
      <Drawer
        open={Boolean(selected)}
        size={560}
        title={selected?.title}
        onClose={() => setSelected(null)}
      >
        {selected ? (
          <Space orientation="vertical" size={16} style={{ width: '100%' }}>
            <Descriptions column={1} size="small">
              <Descriptions.Item label={t('pages.knowledge.category')}>
                {selected.category ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.knowledge.owner')}>
                {selected.ownerName ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.knowledge.status')}>
                {selected.status}
              </Descriptions.Item>
              <Descriptions.Item label={t('common.version')}>
                {selected.version == null ? '-' : `v${selected.version}`}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.knowledge.publishedAt')}>
                {selected.publishedAt ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.knowledge.summary')}>
                {selected.summary ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.knowledge.content')}>
                <Typography.Paragraph style={{ whiteSpace: 'pre-wrap' }}>
                  {selected.content ?? '-'}
                </Typography.Paragraph>
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.knowledge.usage')}>
                <Table
                  size="small"
                  rowKey="id"
                  pagination={false}
                  dataSource={usage}
                  locale={{ emptyText: t('pages.knowledge.usageEmpty') }}
                  columns={[
                    {
                      title: t('pages.knowledge.usageScene'),
                      dataIndex: 'scene',
                    },
                    {
                      title: t('pages.knowledge.usageUser'),
                      dataIndex: 'userName',
                      render: (value: string | null) => value ?? '-',
                    },
                    {
                      title: t('pages.knowledge.usageAt'),
                      dataIndex: 'createdAt',
                    },
                  ]}
                />
              </Descriptions.Item>
            </Descriptions>
          </Space>
        ) : null}
      </Drawer>
    </PageShell>
  );
}

import { Line } from '@ant-design/plots';
import { useIntl } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Card,
  Col,
  Descriptions,
  Drawer,
  Empty,
  Input,
  InputNumber,
  Modal,
  Row,
  Segmented,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useMemo, useState } from 'react';
import { PageCapabilityAlert } from '@/components/PageCapabilityAlert';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import { usePageCapability } from '@/hooks/usePageCapability';
import {
  addMetricFavorite,
  approveMetricGoal,
  createMetricBenchmark,
  createMetricDefinition,
  createMetricGoal,
  executePackMetricAuto,
  getMetricBenchmarks,
  getMetricBreakdown,
  getMetricFavorites,
  getMetricGoals,
  getPackMetricDefinitions,
  getPackMetricResults,
  getPackMetricSeries,
  type MetricBenchmark,
  type MetricBreakdown,
  type MetricGoal,
  type PackMetricDefinition,
  type PackMetricResult,
  type PackMetricSeries,
  publishMetricDefinition,
  removeMetricFavorite,
  updateMetricDefinition,
} from '@/services/insight';
import { useShell } from '@/shell/context';

function shiftMonth(period: string, delta: number) {
  const [year, month] = period.split('-').map(Number);
  if (!year || !month) return period;
  const date = new Date(year, month - 1 + delta, 1);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}

function formatValue(value: number | null | undefined, unit?: string) {
  if (value == null) return '-';
  if (unit === 'RATIO') return `${(value * 100).toFixed(2)}%`;
  return value.toLocaleString(undefined, { maximumFractionDigits: 2 });
}

function formatDelta(value: number | null, unit?: string) {
  if (value == null) return '-';
  const sign = value > 0 ? '+' : '';
  if (unit === 'RATIO') return `${sign}${(value * 100).toFixed(2)} pp`;
  return `${sign}${value.toLocaleString(undefined, { maximumFractionDigits: 2 })}`;
}

function indexResults(items: PackMetricResult[]) {
  const map: Record<string, PackMetricResult> = {};
  for (const item of items) {
    if (!item.metricCode) continue;
    const existing = map[item.metricCode];
    if (!existing || item.id > existing.id) {
      map[item.metricCode] = item;
    }
  }
  return map;
}

export default function MetricsPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const { period, datasetVersionId } = usePeriod();
  const capability = usePageCapability('metrics');
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const [definitions, setDefinitions] = useState<PackMetricDefinition[]>([]);
  const [current, setCurrent] = useState<Record<string, PackMetricResult>>({});
  const [previous, setPrevious] = useState<Record<string, PackMetricResult>>(
    {},
  );
  const [query, setQuery] = useState('');
  const [department, setDepartment] = useState('');
  const [favoriteOnly, setFavoriteOnly] = useState(false);
  const [favorites, setFavorites] = useState<string[]>([]);
  const [tab, setTab] = useState('performance');
  const [selected, setSelected] = useState<PackMetricDefinition | null>(null);
  const [series, setSeries] = useState<PackMetricSeries | null>(null);
  const [dimension, setDimension] = useState('product');
  const [breakdown, setBreakdown] = useState<MetricBreakdown | null>(null);
  const [failed, setFailed] = useState(false);
  const [busyCode, setBusyCode] = useState<string | null>(null);
  const [goals, setGoals] = useState<MetricGoal[]>([]);
  const [goalOpen, setGoalOpen] = useState(false);
  const [goalMetric, setGoalMetric] = useState('');
  const [goalTarget, setGoalTarget] = useState<number | null>(null);
  const [goalSource, setGoalSource] = useState('');
  const [goalSaving, setGoalSaving] = useState(false);
  const [benchmarks, setBenchmarks] = useState<MetricBenchmark[]>([]);
  const [benchmarkOpen, setBenchmarkOpen] = useState(false);
  const [benchmarkType, setBenchmarkType] = useState('INTERNAL');
  const [benchmarkName, setBenchmarkName] = useState('');
  const [benchmarkValue, setBenchmarkValue] = useState<number | null>(null);
  const [benchmarkSource, setBenchmarkSource] = useState('');
  const [benchmarkSaving, setBenchmarkSaving] = useState(false);
  const [definitionOpen, setDefinitionOpen] = useState(false);
  const [draftCode, setDraftCode] = useState('');
  const [draftName, setDraftName] = useState('');
  const [draftUnit, setDraftUnit] = useState('CNY');
  const [draftFormula, setDraftFormula] = useState('');
  const [draftDepartment, setDraftDepartment] = useState('');
  const [draftDefinition, setDraftDefinition] = useState('');
  const [definitionSaving, setDefinitionSaving] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    let active = true;
    getPackMetricDefinitions(token, packCode)
      .then((items) => {
        if (active) {
          setDefinitions(items);
          setFailed(false);
        }
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token, packCode]);

  useEffect(() => {
    if (!token) return;
    getMetricFavorites(token)
      .then(setFavorites)
      .catch(() => setFavorites([]));
  }, [token]);

  useEffect(() => {
    if (!token || tab !== 'goals') return;
    getMetricGoals(token, period)
      .then(setGoals)
      .catch(() => setGoals([]));
  }, [token, tab, period]);

  useEffect(() => {
    if (!token || !selected || !datasetVersionId) return;
    let active = true;
    getMetricBreakdown(token, selected.code, datasetVersionId, dimension)
      .then((value) => {
        if (active) setBreakdown(value);
      })
      .catch(() => {
        if (active) setBreakdown(null);
      });
    return () => {
      active = false;
    };
  }, [token, selected, datasetVersionId, dimension]);

  useEffect(() => {
    if (!token || !period) return;
    let active = true;
    Promise.all([
      getPackMetricResults(token, packCode, undefined, period),
      getPackMetricResults(token, packCode, undefined, shiftMonth(period, -1)),
    ])
      .then(([currentItems, previousItems]) => {
        if (!active) return;
        setCurrent(indexResults(currentItems));
        setPrevious(indexResults(previousItems));
      })
      .catch(() => {
        if (active) {
          setCurrent({});
          setPrevious({});
        }
      });
    return () => {
      active = false;
    };
  }, [token, packCode, period]);

  const departments = useMemo(
    () =>
      Array.from(
        new Set(
          definitions
            .map((item) => item.department)
            .filter((item): item is string => Boolean(item)),
        ),
      ).sort(),
    [definitions],
  );

  const filtered = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    return definitions.filter((item) => {
      if (department && item.department !== department) return false;
      if (favoriteOnly && !favorites.includes(item.code)) return false;
      if (!keyword) return true;
      return [item.name, item.code, item.definition, item.formula]
        .filter(Boolean)
        .join(' ')
        .toLowerCase()
        .includes(keyword);
    });
  }, [definitions, department, favoriteOnly, favorites, query]);

  const toggleFavorite = async (code: string) => {
    if (!token) return;
    try {
      const next = favorites.includes(code)
        ? await removeMetricFavorite(token, code)
        : await addMetricFavorite(token, code);
      setFavorites(next);
    } catch {
      // Keep the previous state when the favorite endpoint is unavailable.
    }
  };

  const openDetail = (definition: PackMetricDefinition) => {
    setSelected(definition);
    setSeries(null);
    setBenchmarks([]);
    if (!token) return;
    getMetricBenchmarks(token, definition.code)
      .then(setBenchmarks)
      .catch(() => setBenchmarks([]));
    const periods = Array.from({ length: 12 }, (_, index) =>
      shiftMonth(period, index - 11),
    );
    getPackMetricSeries(token, definition.code, packCode, periods)
      .then(setSeries)
      .catch(() => setSeries(null));
  };

  const runMetric = async (code: string) => {
    if (!token) return;
    setBusyCode(code);
    try {
      const result = await executePackMetricAuto(token, code, packCode, period);
      setCurrent((items) => ({ ...items, [code]: result }));
      setFailed(false);
    } catch {
      setFailed(true);
    } finally {
      setBusyCode(null);
    }
  };

  const saveGoal = async () => {
    if (!token || !goalMetric || goalTarget == null) return;
    setGoalSaving(true);
    try {
      const created = await createMetricGoal(token, {
        metricCode: goalMetric,
        period,
        targetValue: goalTarget,
        source: goalSource || undefined,
      });
      setGoals((items) => [created, ...items]);
      setGoalOpen(false);
      setGoalMetric('');
      setGoalTarget(null);
      setGoalSource('');
    } catch {
      setFailed(true);
    } finally {
      setGoalSaving(false);
    }
  };

  const approveGoal = async (id: number) => {
    if (!token) return;
    try {
      const approved = await approveMetricGoal(token, id);
      setGoals((items) =>
        items.map((item) => (item.id === approved.id ? approved : item)),
      );
    } catch {
      setFailed(true);
    }
  };

  const saveBenchmark = async () => {
    if (!token || !selected || !benchmarkName.trim()) return;
    setBenchmarkSaving(true);
    try {
      const created = await createMetricBenchmark(token, {
        metricCode: selected.code,
        benchmarkType,
        name: benchmarkName.trim(),
        value: benchmarkValue ?? undefined,
        source: benchmarkSource || undefined,
        startPeriod: period,
      });
      setBenchmarks((items) => [created, ...items]);
      setBenchmarkOpen(false);
      setBenchmarkName('');
      setBenchmarkValue(null);
      setBenchmarkSource('');
    } catch {
      setFailed(true);
    } finally {
      setBenchmarkSaving(false);
    }
  };

  const saveDefinition = async () => {
    if (
      !token ||
      !draftCode.trim() ||
      !draftName.trim() ||
      !draftFormula.trim()
    ) {
      return;
    }
    setDefinitionSaving(true);
    try {
      const payload = {
        code: draftCode.trim(),
        name: draftName.trim(),
        unit: draftUnit || undefined,
        formula: draftFormula.trim(),
        department: draftDepartment || undefined,
        definition: draftDefinition || undefined,
      };
      if (editingId) {
        await updateMetricDefinition(token, packCode, editingId, payload);
      } else {
        await createMetricDefinition(token, packCode, payload);
      }
      setDefinitionOpen(false);
      setEditingId(null);
      setDraftCode('');
      setDraftName('');
      setDraftFormula('');
      setDraftDepartment('');
      setDraftDefinition('');
      setDefinitions(await getPackMetricDefinitions(token, packCode));
    } catch {
      setFailed(true);
    } finally {
      setDefinitionSaving(false);
    }
  };

  const publishDefinition = async (id: number) => {
    if (!token) return;
    try {
      await publishMetricDefinition(token, packCode, id);
      setDefinitions(await getPackMetricDefinitions(token, packCode));
    } catch {
      setFailed(true);
    }
  };

  const managementColumns: TableColumnsType<PackMetricDefinition> = [
    { title: t('pages.metrics.code'), dataIndex: 'code', width: 130 },
    { title: t('pages.metrics.name'), dataIndex: 'name' },
    {
      title: t('pages.metrics.department'),
      dataIndex: 'department',
      width: 140,
      render: (value: string | null | undefined) => value ?? '-',
    },
    { title: t('pages.metrics.unit'), dataIndex: 'unit', width: 90 },
    { title: t('pages.metrics.definition'), dataIndex: 'definition' },
    {
      title: t('common.status'),
      dataIndex: 'status',
      width: 110,
      render: (value: string | null | undefined) => <Tag>{value ?? '-'}</Tag>,
    },
    {
      title: '',
      width: 150,
      render: (_, record) => (
        <Space size={0}>
          <Button
            size="small"
            type="link"
            onClick={() => {
              setEditingId(record.id ?? null);
              setDraftCode(record.code);
              setDraftName(record.name);
              setDraftUnit(record.unit ?? 'CNY');
              setDraftFormula(record.formula ?? '');
              setDraftDepartment(record.department ?? '');
              setDraftDefinition(record.definition ?? '');
              setDefinitionOpen(true);
            }}
          >
            {t('pages.metrics.edit')}
          </Button>
          <Button
            size="small"
            type="link"
            loading={busyCode === record.code}
            onClick={() => void runMetric(record.code)}
          >
            {t('pages.metrics.packExecute')}
          </Button>
          {record.status === 'DRAFT' && record.id ? (
            <Button
              size="small"
              type="link"
              onClick={() => void publishDefinition(record.id as number)}
            >
              {t('pages.metrics.publish')}
            </Button>
          ) : null}
        </Space>
      ),
    },
  ];

  const exportCsv = () => {
    const header = ['code', 'name', 'department', 'unit', 'value', 'mom'];
    const lines = filtered.map((definition) => {
      const value = current[definition.code]?.value ?? null;
      const previousValue = previous[definition.code]?.value ?? null;
      const delta =
        value != null && previousValue != null ? value - previousValue : null;
      return [
        definition.code,
        definition.name,
        definition.department ?? '',
        definition.unit,
        value ?? '',
        delta ?? '',
      ]
        .map((cell) => `"${String(cell).replace(/"/g, '""')}"`)
        .join(',');
    });
    const blob = new Blob(
      [`\ufeff${[header.join(','), ...lines].join('\n')}`],
      {
        type: 'text/csv;charset=utf-8',
      },
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `metrics-${period}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  };

  const performance = (
    <>
      <Space wrap style={{ marginBottom: 16 }}>
        <Input.Search
          allowClear
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder={t('pages.metrics.search')}
          style={{ width: 280 }}
        />
        <Select
          value={department}
          onChange={setDepartment}
          options={[
            { value: '', label: t('pages.metrics.allDepartments') },
            ...departments.map((item) => ({ value: item, label: item })),
          ]}
          style={{ width: 180 }}
        />
        <Segmented
          value={favoriteOnly ? 'favorite' : 'all'}
          onChange={(value) => setFavoriteOnly(value === 'favorite')}
          options={[
            { label: t('pages.metrics.favorites'), value: 'favorite' },
            { label: t('pages.metrics.allMetrics'), value: 'all' },
          ]}
        />
        <Button onClick={exportCsv}>{t('pages.metrics.export')}</Button>
      </Space>
      {filtered.length ? (
        <Row gutter={[16, 16]}>
          {filtered.map((definition) => {
            const value = current[definition.code]?.value ?? null;
            const previousValue = previous[definition.code]?.value ?? null;
            const delta =
              value != null && previousValue != null
                ? value - previousValue
                : null;
            return (
              <Col xs={24} md={12} xl={8} key={definition.code}>
                <Card
                  size="small"
                  hoverable
                  onClick={() => openDetail(definition)}
                  extra={
                    <Button
                      size="small"
                      type="text"
                      onClick={(event) => {
                        event.stopPropagation();
                        void toggleFavorite(definition.code);
                      }}
                    >
                      {favorites.includes(definition.code) ? '★' : '☆'}
                    </Button>
                  }
                  title={
                    <Space>
                      <Typography.Text strong>
                        {definition.name}
                      </Typography.Text>
                      <Tag>{definition.code}</Tag>
                    </Space>
                  }
                >
                  <Typography.Title level={4} style={{ margin: 0 }}>
                    {formatValue(value, definition.unit)}
                  </Typography.Title>
                  <Typography.Text type="secondary">
                    {t('pages.metrics.mom')}:{' '}
                    {formatDelta(delta, definition.unit)}
                  </Typography.Text>
                  <Typography.Paragraph
                    type="secondary"
                    ellipsis={{ rows: 2 }}
                    style={{ marginTop: 8, marginBottom: 0 }}
                  >
                    {definition.definition ?? definition.formula}
                  </Typography.Paragraph>
                  <Typography.Link style={{ marginTop: 8, display: 'block' }}>
                    {t('pages.metrics.detailOpen')} →
                  </Typography.Link>
                </Card>
              </Col>
            );
          })}
        </Row>
      ) : (
        <Empty description={t('pages.metrics.packEmpty')} />
      )}
    </>
  );

  const goalsTab = (
    <>
      <Space style={{ marginBottom: 12 }}>
        <Button type="primary" onClick={() => setGoalOpen(true)}>
          {t('pages.metrics.goalCreate')}
        </Button>
      </Space>
      <Table
        size="small"
        rowKey="id"
        pagination={false}
        dataSource={goals}
        locale={{ emptyText: t('pages.metrics.goalEmpty') }}
        columns={[
          { title: t('pages.metrics.goalMetric'), dataIndex: 'metricCode' },
          { title: t('common.period'), dataIndex: 'period', width: 110 },
          {
            title: t('pages.metrics.department'),
            dataIndex: 'department',
            width: 140,
          },
          {
            title: t('pages.metrics.goalTarget'),
            dataIndex: 'targetValue',
            width: 140,
          },
          { title: t('pages.metrics.unit'), dataIndex: 'unit', width: 90 },
          { title: t('pages.metrics.goalSource'), dataIndex: 'source' },
          {
            title: t('pages.metrics.goalStatus'),
            dataIndex: 'status',
            width: 120,
            render: (value: string) => <Tag>{value}</Tag>,
          },
          {
            title: '',
            width: 90,
            render: (_, record) =>
              record.status === 'DRAFT' ? (
                <Button
                  size="small"
                  onClick={() => void approveGoal(record.id)}
                >
                  {t('pages.metrics.goalApprove')}
                </Button>
              ) : null,
          },
        ]}
      />
    </>
  );

  const management = (
    <>
      <Space style={{ marginBottom: 12 }}>
        <Button
          type="primary"
          onClick={() => {
            setEditingId(null);
            setDraftCode('');
            setDraftName('');
            setDraftFormula('');
            setDraftDepartment('');
            setDraftDefinition('');
            setDefinitionOpen(true);
          }}
        >
          {t('pages.metrics.newDefinition')}
        </Button>
      </Space>
      <Table
        size="small"
        rowKey="code"
        pagination={false}
        dataSource={definitions}
        columns={managementColumns}
      />
    </>
  );

  return (
    <PageShell
      title={t('menu.metrics')}
      description={t('pages.metrics.description')}
    >
      <PageCapabilityAlert capability={capability} />
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.metrics.loadFailed')}
        />
      ) : null}
      <Tabs
        activeKey={tab}
        onChange={setTab}
        items={[
          {
            key: 'performance',
            label: t('pages.metrics.tab.performance'),
            children: performance,
          },
          {
            key: 'goals',
            label: t('pages.metrics.tab.goals'),
            children: goalsTab,
          },
          {
            key: 'management',
            label: t('pages.metrics.tab.management'),
            children: management,
          },
        ]}
      />
      <Modal
        open={goalOpen}
        title={t('pages.metrics.goalCreate')}
        okText={t('common.save')}
        confirmLoading={goalSaving}
        onOk={() => void saveGoal()}
        onCancel={() => setGoalOpen(false)}
      >
        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
          <Select
            value={goalMetric || undefined}
            onChange={setGoalMetric}
            placeholder={t('pages.metrics.goalMetric')}
            options={definitions.map((item) => ({
              value: item.code,
              label: `${item.name} (${item.code})`,
            }))}
            style={{ width: '100%' }}
          />
          <InputNumber
            value={goalTarget ?? undefined}
            onChange={(value) => setGoalTarget(value ?? null)}
            placeholder={t('pages.metrics.goalTarget')}
            style={{ width: '100%' }}
          />
          <Input
            value={goalSource}
            onChange={(event) => setGoalSource(event.target.value)}
            placeholder={t('pages.metrics.goalSource')}
          />
        </Space>
      </Modal>
      <Modal
        open={benchmarkOpen}
        title={t('pages.metrics.benchmarkCreate')}
        okText={t('common.save')}
        confirmLoading={benchmarkSaving}
        onOk={() => void saveBenchmark()}
        onCancel={() => setBenchmarkOpen(false)}
      >
        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
          <Select
            value={benchmarkType}
            onChange={setBenchmarkType}
            options={[
              {
                value: 'INTERNAL',
                label: t('pages.metrics.benchmarkType.internal'),
              },
              {
                value: 'INDUSTRY',
                label: t('pages.metrics.benchmarkType.industry'),
              },
              {
                value: 'HISTORY_MEDIAN',
                label: t('pages.metrics.benchmarkType.history'),
              },
            ]}
            style={{ width: '100%' }}
          />
          <Input
            value={benchmarkName}
            onChange={(event) => setBenchmarkName(event.target.value)}
            placeholder={t('pages.metrics.benchmarkName')}
          />
          <InputNumber
            value={benchmarkValue ?? undefined}
            onChange={(value) => setBenchmarkValue(value ?? null)}
            placeholder={t('pages.metrics.benchmarkValue')}
            style={{ width: '100%' }}
          />
          <Input
            value={benchmarkSource}
            onChange={(event) => setBenchmarkSource(event.target.value)}
            placeholder={t('pages.metrics.benchmarkSource')}
          />
        </Space>
      </Modal>
      <Modal
        open={definitionOpen}
        title={
          editingId ? t('pages.metrics.edit') : t('pages.metrics.newDefinition')
        }
        okText={t('common.save')}
        confirmLoading={definitionSaving}
        onOk={() => void saveDefinition()}
        onCancel={() => setDefinitionOpen(false)}
      >
        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
          <Input
            value={draftCode}
            onChange={(event) => setDraftCode(event.target.value)}
            placeholder={t('pages.metrics.code')}
          />
          <Input
            value={draftName}
            onChange={(event) => setDraftName(event.target.value)}
            placeholder={t('pages.metrics.name')}
          />
          <Input
            value={draftUnit}
            onChange={(event) => setDraftUnit(event.target.value)}
            placeholder={t('pages.metrics.unit')}
          />
          <Input
            value={draftFormula}
            onChange={(event) => setDraftFormula(event.target.value)}
            placeholder={t('pages.metrics.formula')}
          />
          <Input
            value={draftDepartment}
            onChange={(event) => setDraftDepartment(event.target.value)}
            placeholder={t('pages.metrics.department')}
          />
          <Input
            value={draftDefinition}
            onChange={(event) => setDraftDefinition(event.target.value)}
            placeholder={t('pages.metrics.definition')}
          />
        </Space>
      </Modal>
      <Drawer
        open={Boolean(selected)}
        size={620}
        title={selected?.name}
        onClose={() => setSelected(null)}
      >
        {selected ? (
          <Space orientation="vertical" size={16} style={{ width: '100%' }}>
            <Descriptions column={2} size="small">
              <Descriptions.Item label={t('pages.metrics.code')}>
                {selected.code}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.metrics.unit')}>
                {selected.unit}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.metrics.department')}>
                {selected.department ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('common.version')}>
                {selected.version}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.metrics.definition')} span={2}>
                {selected.definition ?? selected.formula}
              </Descriptions.Item>
              <Descriptions.Item
                label={t('pages.metrics.limitations')}
                span={2}
              >
                {selected.limitations ?? '-'}
              </Descriptions.Item>
            </Descriptions>
            <Card
              size="small"
              title={t('pages.metrics.benchmarkTitle')}
              extra={
                <Button size="small" onClick={() => setBenchmarkOpen(true)}>
                  {t('pages.metrics.benchmarkCreate')}
                </Button>
              }
            >
              <Table
                size="small"
                rowKey="id"
                pagination={false}
                dataSource={benchmarks}
                locale={{ emptyText: t('pages.metrics.benchmarkEmpty') }}
                columns={[
                  {
                    title: t('pages.metrics.benchmarkType'),
                    dataIndex: 'benchmarkType',
                    width: 110,
                  },
                  {
                    title: t('pages.metrics.benchmarkName'),
                    dataIndex: 'name',
                  },
                  {
                    title: t('pages.metrics.benchmarkValue'),
                    dataIndex: 'value',
                    width: 120,
                  },
                  {
                    title: t('pages.metrics.benchmarkSource'),
                    dataIndex: 'source',
                  },
                  {
                    title: t('common.period'),
                    dataIndex: 'startPeriod',
                    width: 100,
                  },
                ]}
              />
            </Card>
            <Card
              size="small"
              title={t('pages.metrics.breakdownTitle')}
              extra={
                <Select
                  size="small"
                  value={dimension}
                  onChange={setDimension}
                  options={[
                    {
                      value: 'product',
                      label: t('pages.metrics.dimension.product'),
                    },
                    {
                      value: 'customer',
                      label: t('pages.metrics.dimension.customer'),
                    },
                    {
                      value: 'production_line',
                      label: t('pages.metrics.dimension.line'),
                    },
                    {
                      value: 'order_line',
                      label: t('pages.metrics.dimension.orderLine'),
                    },
                  ]}
                  style={{ width: 110 }}
                />
              }
            >
              <Table
                size="small"
                rowKey="objectKey"
                pagination={false}
                dataSource={breakdown?.items ?? []}
                locale={{ emptyText: t('pages.metrics.breakdownEmpty') }}
                columns={[
                  {
                    title: t('pages.metrics.dimension'),
                    dataIndex: 'objectKey',
                  },
                  {
                    title: t('pages.metrics.value'),
                    dataIndex: 'value',
                    width: 160,
                  },
                ]}
              />
            </Card>
            <Card size="small" title={t('pages.metrics.series')}>
              {series?.points?.some((point) => point.value != null) ? (
                <Line
                  data={series.points
                    .filter((point) => point.value != null)
                    .map((point) => ({
                      period: point.period,
                      value: point.value,
                    }))}
                  xField="period"
                  yField="value"
                  height={220}
                  point={{ size: 3 }}
                />
              ) : (
                <Empty description={t('pages.metrics.noData')} />
              )}
              <Table
                size="small"
                rowKey="period"
                pagination={false}
                dataSource={series?.points ?? []}
                columns={[
                  {
                    title: t('pages.metrics.code'),
                    dataIndex: 'period',
                    width: 120,
                  },
                  {
                    title: t('pages.metrics.value'),
                    dataIndex: 'value',
                    render: (value: number | null) =>
                      formatValue(value, selected.unit),
                  },
                ]}
              />
            </Card>
          </Space>
        ) : null}
      </Drawer>
    </PageShell>
  );
}

import { Line } from '@ant-design/plots';
import { useIntl, useNavigate } from '@umijs/max';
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
import { useEffect, useMemo, useRef, useState } from 'react';
import {
  MetricEvidence,
  resultUnit,
  resultValue,
} from '@/components/MetricEvidence';
import { MetricPerformanceSummary } from '@/components/MetricPerformanceSummary';
import { MetricVersionPicker } from '@/components/MetricVersionPicker';
import { PageCapabilityAlert } from '@/components/PageCapabilityAlert';
import { PageShell } from '@/components/PageShell';
import {
  useMetricPeriod,
  usePeriod,
  useReportSelection,
} from '@/context/PeriodContext';
import { usePageCapability } from '@/hooks/usePageCapability';
import {
  approvedMetricTarget,
  filterMetricDefinitions,
  getMetricCategories,
  getStaleMetricFavorites,
  getTrendPeriods,
  METRIC_FILTER_MODES,
  type MetricFilterMode,
  matchesMetricEvidence,
} from '@/pages/metricsModel';
import {
  addMetricFavorite,
  approveMetricGoal,
  createMetricBenchmark,
  createMetricDefinition,
  createMetricGoal,
  executePackMetric,
  getMetricBenchmarks,
  getMetricFavorites,
  getMetricGoals,
  getMetricPerformance,
  getPackMetricDefinitions,
  getPackMetricSeries,
  type MetricBenchmark,
  type MetricGoal,
  MetricResultConflict,
  type PackMetricDefinition,
  type PackMetricResult,
  type PackMetricSeries,
  type PackMetricSeriesPoint,
  publishMetricDefinition,
  removeMetricFavorite,
  updateMetricDefinition,
} from '@/services/insight';
import { reportPerspectivesForMetric } from '@/services/reportMetrics';
import { useShell } from '@/shell/context';

const TREND_WINDOWS = [3, 6, 12] as const;
type TrendWindow = (typeof TREND_WINDOWS)[number];
type MetricView = 'card' | 'list';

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

function MetricComparison({
  result,
  goals,
}: {
  result: PackMetricResult;
  goals: MetricGoal[];
}) {
  const intl = useIntl();
  const [personal, setPersonal] = useState<number | null>(null);
  const label = intl.formatMessage({ id: 'pages.metrics.personalComparison' });
  const target = approvedMetricTarget(result, goals);
  const unit = result.unit ?? '';
  const ratio = unit === 'RATIO';
  const percentScale = 100;
  const difference =
    result.value != null && personal != null
      ? result.value - (ratio ? personal / percentScale : personal)
      : null;
  return (
    <Space orientation="vertical" size="small">
      {target != null && (
        <Typography.Text>
          {intl.formatMessage(
            { id: 'pages.metrics.approvedTarget' },
            {
              value: resultValue({ ...result, value: target }, (id) =>
                intl.formatMessage({ id }),
              ),
            },
          )}
        </Typography.Text>
      )}
      <Space wrap>
        {label}
        <InputNumber
          aria-label={label}
          value={personal}
          onChange={setPersonal}
          suffix={ratio ? '%' : unit}
          style={{ width: 150 }}
        />
        {difference != null &&
          intl.formatMessage(
            { id: 'pages.metrics.personalDifference' },
            {
              value: `${formatDelta(difference, unit)}${ratio ? '' : ` ${unit}`}`,
            },
          )}
      </Space>
    </Space>
  );
}

function indexResults(items: PackMetricResult[]) {
  return Object.fromEntries(items.map((item) => [item.metricCode, item]));
}

function trendPointFromEvent(
  event: unknown,
): PackMetricSeriesPoint | undefined {
  if (!event || typeof event !== 'object') return undefined;
  const eventRecord = event as { type?: string; data?: unknown };
  // The plot wrapper forwards the native click type, not just the event channel.
  if (eventRecord.type !== 'click' && eventRecord.type !== 'element:click')
    return undefined;
  let candidate = eventRecord.data;
  if (candidate && typeof candidate === 'object' && 'data' in candidate) {
    candidate = (candidate as { data?: unknown }).data;
  }
  if (candidate && typeof candidate === 'object' && 'data' in candidate) {
    candidate = (candidate as { data?: unknown }).data;
  }
  if (!candidate || typeof candidate !== 'object') return undefined;
  const point = candidate as Partial<PackMetricSeriesPoint>;
  return typeof point.period === 'string' &&
    Number.isSafeInteger(point.resultId) &&
    (point.resultId ?? 0) > 0
    ? (point as PackMetricSeriesPoint)
    : undefined;
}

export default function MetricsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const { includeResult } = useReportSelection();
  const token = shell.getToken();
  const { period, items } = usePeriod();
  const { version, results, remember } = useMetricPeriod();
  const datasetVersionId = version?.id;
  const current = useMemo(() => indexResults(results ?? []), [results]);
  const capability = usePageCapability('metrics');
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const [definitions, setDefinitions] = useState<PackMetricDefinition[]>([]);
  const [previous, setPrevious] = useState<Record<string, PackMetricResult>>(
    {},
  );
  const [query, setQuery] = useState('');
  const [department, setDepartment] = useState('');
  const [category, setCategory] = useState('');
  const [filterMode, setFilterMode] = useState<MetricFilterMode>(
    METRIC_FILTER_MODES.ALL,
  );
  const [view, setView] = useState<MetricView>('card');
  const [favorites, setFavorites] = useState<string[]>([]);
  const favoriteRequest = useRef(0);
  const [tab, setTab] = useState('performance');
  const [selected, setSelected] = useState<PackMetricDefinition | null>(null);
  const [series, setSeries] = useState<PackMetricSeries | null>(null);
  const [seriesError, setSeriesError] = useState<string>();
  const [trendWindow, setTrendWindow] = useState<TrendWindow>(6);
  const evidenceTop = useRef<HTMLDivElement>(null);
  const [historical, setHistorical] = useState<PackMetricSeriesPoint>();
  const selectedResult = selected ? current[selected.code] : undefined;
  const evidenceId = historical?.resultId ?? selectedResult?.id;
  const [conflict, setConflict] = useState(false);
  const [failed, setFailed] = useState(false);
  const [performanceRequest, setPerformanceRequest] = useState(0);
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
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);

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
    const request = ++favoriteRequest.current;
    setFavorites([]);
    if (!token) return;
    getMetricFavorites(token)
      .then((items) => {
        if (request === favoriteRequest.current) setFavorites(items);
      })
      .catch(() => {
        if (request === favoriteRequest.current) setFailed(true);
      });
  }, [token]);

  useEffect(() => {
    setGoals([]);
    if (!token || !period) return;
    let active = true;
    getMetricGoals(token, period)
      .then((items) => {
        if (active) setGoals(items);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token, period]);

  useEffect(() => {
    setSelected(null);
    setSeries(null);
    setHistorical(undefined);
    setConflict(false);
    if (!token || !period || !version) return;
    let active = true;
    setFailed(false);
    getMetricPerformance(token, packCode, period, version)
      .then((rows) => {
        if (active) remember(rows);
      })
      .catch((error) => {
        if (!active) return;
        remember([]);
        if (error instanceof MetricResultConflict) setConflict(true);
        else setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token, packCode, period, version, remember, performanceRequest]);

  useEffect(() => {
    setPrevious({});
    const prior = shiftMonth(period, -1);
    const choices = items.find((item) => item.period === prior)?.versions;
    if (!token || choices?.length !== 1) return;
    let active = true;
    getMetricPerformance(token, packCode, prior, choices[0])
      .then((rows) => {
        if (active) setPrevious(indexResults(rows));
      })
      .catch(() => {
        if (active) setPrevious({});
      });
    return () => {
      active = false;
    };
  }, [token, packCode, period, items]);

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
  const categories = useMemo(
    () => getMetricCategories(definitions),
    [definitions],
  );

  const filtered = useMemo(
    () =>
      filterMetricDefinitions(definitions, {
        query,
        department,
        category,
        mode: filterMode,
        favorites: new Set(favorites),
        results: current,
        goals,
      }),
    [
      category,
      current,
      definitions,
      department,
      favorites,
      filterMode,
      goals,
      query,
    ],
  );
  const staleFavorites = useMemo(
    () => getStaleMetricFavorites(favorites, definitions),
    [definitions, favorites],
  );

  const toggleFavorite = async (code: string) => {
    if (!token) return;
    const request = ++favoriteRequest.current;
    try {
      const next = favorites.includes(code)
        ? await removeMetricFavorite(token, code)
        : await addMetricFavorite(token, code);
      if (request === favoriteRequest.current) setFavorites(next);
    } catch {
      if (request === favoriteRequest.current) setFailed(true);
    }
  };

  const openDetail = (definition: PackMetricDefinition) => {
    setSelected(definition);
    setBenchmarks([]);
    setSeries(null);
    setHistorical(undefined);
  };

  useEffect(() => {
    if (!token || !selected) return;
    let active = true;
    getMetricBenchmarks(token, selected.code)
      .then((items) => {
        if (active) setBenchmarks(items);
      })
      .catch(() => {
        if (active) setBenchmarks([]);
      });
    return () => {
      active = false;
    };
  }, [selected, token]);

  useEffect(() => {
    if (!token || !selected) return;
    const periods = getTrendPeriods(period, trendWindow);
    setSeriesError(undefined);
    if (!periods.length) {
      setSeries(null);
      return;
    }
    let active = true;
    setSeries(null);
    getPackMetricSeries(
      token,
      selected.code,
      packCode,
      periods,
      current[selected.code]?.id,
    )
      .then((value) => {
        if (!active) return;
        if (
          !Array.isArray(value?.points) ||
          (value.points.length &&
            (value.code !== selected.code ||
              value.unit !== selected.unit ||
              value.points.length !== periods.length ||
              value.points.some(
                (point, index) => point.period !== periods[index],
              )))
        )
          throw new MetricResultConflict();
        setSeries(value);
      })
      .catch((error) => {
        if (!active) return;
        const badRequest = 400;
        setSeriesError(
          error instanceof MetricResultConflict ||
            error?.response?.status === badRequest
            ? 'pages.metrics.conflict'
            : 'pages.metrics.loadFailed',
        );
      });
    return () => {
      active = false;
    };
  }, [current, packCode, period, selected, token, trendWindow]);

  const openHistoricalResult = (point: PackMetricSeriesPoint) => {
    const published = series?.points.find(
      (item) =>
        item.period === point.period && item.resultId === point.resultId,
    );
    if (!published?.resultId) return;
    setHistorical(
      published.resultId === selectedResult?.id ? undefined : published,
    );
  };

  useEffect(() => {
    if (historical) evidenceTop.current?.scrollIntoView?.({ block: 'start' });
  }, [historical]);

  const handleTrendEvent = (_chart: unknown, event: unknown) => {
    const point = trendPointFromEvent(event);
    if (point) openHistoricalResult(point);
  };

  const runMetric = async (code: string) => {
    if (!token || !version) return;
    setBusyCode(code);
    try {
      const result = await executePackMetric(
        token,
        code,
        packCode,
        period,
        version,
      );
      remember([
        ...(results ?? []).filter((item) => item.metricCode !== code),
        result,
      ]);
      setConflict(false);
      setFailed(false);
    } catch (error) {
      if (error instanceof MetricResultConflict) setConflict(true);
      else setFailed(true);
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
            disabled={!datasetVersionId || busyCode !== null}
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
        <Select
          allowClear
          value={category || undefined}
          onChange={(value) => setCategory(value ?? '')}
          options={categories.map((item) => ({ value: item, label: item }))}
          placeholder={t('pages.metrics.categories')}
          style={{ width: 160 }}
        />
        <Segmented
          value={filterMode}
          onChange={(value) => setFilterMode(value as MetricFilterMode)}
          options={[
            {
              label: t('pages.metrics.allMetrics'),
              value: METRIC_FILTER_MODES.ALL,
            },
            {
              label: t('pages.metrics.favorites'),
              value: METRIC_FILTER_MODES.FAVORITE,
            },
            {
              label: t('pages.metrics.belowGoal'),
              value: METRIC_FILTER_MODES.BELOW_GOAL,
            },
          ]}
        />
        <Segmented
          value={view}
          onChange={(value) => setView(value as MetricView)}
          options={[
            { label: t('pages.metrics.cardView'), value: 'card' },
            { label: t('pages.metrics.listView'), value: 'list' },
          ]}
        />
        <Button onClick={exportCsv}>{t('pages.metrics.export')}</Button>
      </Space>
      {!filtered.length ? (
        <Empty description={t('pages.metrics.filterEmpty')} />
      ) : view === 'list' ? (
        <Table
          size="small"
          rowKey="code"
          pagination={false}
          dataSource={filtered}
          onRow={(record) => ({
            onClick: () => openDetail(record),
          })}
          columns={[
            {
              title: t('pages.metrics.name'),
              dataIndex: 'name',
              render: (value: string, record: PackMetricDefinition) => (
                <Button type="link" onClick={() => openDetail(record)}>
                  {value}
                </Button>
              ),
            },
            { title: t('pages.metrics.code'), dataIndex: 'code', width: 130 },
            {
              title: t('pages.metrics.categories'),
              dataIndex: 'tags',
              render: (value: string[] | undefined) =>
                value?.length ? value.join(', ') : '-',
            },
            {
              title: t('pages.metrics.department'),
              dataIndex: 'department',
              render: (value: string | null | undefined) => value ?? '-',
            },
            {
              title: t('pages.metrics.value'),
              render: (_, record: PackMetricDefinition) =>
                resultValue(current[record.code], t),
            },
            {
              title: t('pages.metrics.mom'),
              render: (_, record: PackMetricDefinition) => {
                const value = current[record.code]?.value ?? null;
                const previousValue = previous[record.code]?.value ?? null;
                const delta =
                  value != null && previousValue != null
                    ? value - previousValue
                    : null;
                return formatDelta(delta, record.unit);
              },
            },
            {
              title: '',
              width: 64,
              render: (_, record: PackMetricDefinition) => (
                <Button
                  type="text"
                  aria-label={
                    favorites.includes(record.code)
                      ? t('pages.metrics.unfavorite')
                      : t('pages.metrics.favorite')
                  }
                  onClick={(event) => {
                    event.stopPropagation();
                    void toggleFavorite(record.code);
                  }}
                >
                  {favorites.includes(record.code) ? '★' : '☆'}
                </Button>
              ),
            },
          ]}
        />
      ) : (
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
                      aria-label={
                        favorites.includes(definition.code)
                          ? t('pages.metrics.unfavorite')
                          : t('pages.metrics.favorite')
                      }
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
                    {resultValue(current[definition.code], t)}
                  </Typography.Title>
                  {current[definition.code] && (
                    <Typography.Text type="secondary">
                      {t('pages.metrics.resultId')} #
                      {current[definition.code].id} ·{' '}
                      {current[definition.code].asOf}
                    </Typography.Text>
                  )}
                  <Typography.Paragraph type="secondary">
                    {t('pages.metrics.mom')}:{' '}
                    {formatDelta(delta, definition.unit)}
                  </Typography.Paragraph>
                  <Space size={[4, 4]} wrap>
                    {(definition.tags ?? []).map((tag) => (
                      <Tag key={tag}>{tag}</Tag>
                    ))}
                  </Space>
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
      <MetricVersionPicker />
      {conflict && <Alert type="warning" title={t('pages.metrics.conflict')} />}
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.metrics.loadFailed')}
          action={
            <Button
              size="small"
              onClick={() => setPerformanceRequest((value) => value + 1)}
            >
              {t('common.refresh')}
            </Button>
          }
        />
      ) : null}
      {staleFavorites.length > 0 ? (
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.metrics.legacyFavorites', {
            codes: staleFavorites.join(', '),
          })}
        />
      ) : null}
      <MetricPerformanceSummary
        period={period}
        definitions={definitions}
        current={current}
        previous={previous}
        onOpen={openDetail}
        t={t}
      />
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
          <Space
            ref={evidenceTop}
            orientation="vertical"
            size={16}
            style={{ width: '100%' }}
          >
            {historical && (
              <Alert
                type="info"
                showIcon
                title={t('pages.metrics.historicalResult', {
                  period: historical.period,
                })}
                action={
                  <Button size="small" onClick={() => setHistorical(undefined)}>
                    {t('pages.metrics.backToPeriod', { period })}
                  </Button>
                }
              />
            )}
            {evidenceId ? (
              <MetricEvidence
                id={evidenceId}
                matches={(result) =>
                  matchesMetricEvidence(
                    result,
                    packCode,
                    selected,
                    historical ?? selectedResult,
                  )
                }
              >
                {(result) => (
                  <Space orientation="vertical" style={{ width: '100%' }}>
                    <MetricComparison
                      key={result.id}
                      result={result}
                      goals={goals}
                    />
                    {result.value != null &&
                      result.status === 'COMPUTED' &&
                      result.scopeType === 'ALL' &&
                      result.scopeKey == null &&
                      reportPerspectivesForMetric(result.metricCode).map(
                        (perspective) => (
                          <Button
                            key={perspective}
                            type="primary"
                            onClick={() => {
                              includeResult(result, perspective);
                              // Stay inside the slave's memory router under
                              // basename; the host navigate would push AS
                              // global history and unmount this app (F4).
                              navigate('/reports');
                            }}
                          >
                            {perspective === 'SALES' &&
                            result.metricCode === 'AOV'
                              ? t('pages.metrics.includeReport')
                              : t('pages.metrics.includeReportFor', {
                                  view: t(
                                    `pages.reports.outline.${perspective}`,
                                  ),
                                })}
                          </Button>
                        ),
                      )}
                  </Space>
                )}
              </MetricEvidence>
            ) : (
              <Button
                type="primary"
                disabled={!datasetVersionId || busyCode !== null}
                loading={busyCode === selected.code}
                onClick={() => void runMetric(selected.code)}
              >
                {t('pages.metrics.packExecute')}
              </Button>
            )}
            <Descriptions column={2} size="small">
              <Descriptions.Item label={t('pages.metrics.code')}>
                {selected.code}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.metrics.unit')}>
                {resultUnit(selected.unit, t)}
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
            <Card size="small" title={t('pages.metrics.series')}>
              <Space wrap style={{ marginBottom: 8 }}>
                <Typography.Text type="secondary">
                  {t('pages.metrics.trendWindow')}
                </Typography.Text>
                <Segmented
                  value={trendWindow}
                  onChange={(value) =>
                    setTrendWindow(Number(value) as TrendWindow)
                  }
                  options={TREND_WINDOWS.map((value) => ({
                    value,
                    label: t(`pages.metrics.months${value}`),
                  }))}
                />
              </Space>
              {seriesError ? (
                <Alert type="warning" showIcon title={t(seriesError)} />
              ) : series?.points?.some((point) => point.value != null) ? (
                <Line
                  data={series.points.map((point) => ({
                    period: point.period,
                    value: point.value,
                    resultId: point.resultId,
                  }))}
                  xField="period"
                  yField="value"
                  height={220}
                  point={{ size: 4 }}
                  onEvent={handleTrendEvent}
                />
              ) : (
                <Empty description={t('pages.metrics.seriesEmpty')} />
              )}
              <Table
                size="small"
                rowKey="period"
                pagination={false}
                dataSource={series?.points ?? []}
                columns={[
                  {
                    title: t('common.period'),
                    dataIndex: 'period',
                    width: 120,
                    render: (value: string, point: PackMetricSeriesPoint) =>
                      point.resultId ? (
                        <Button
                          type="link"
                          aria-label={t('pages.metrics.openPeriod', {
                            period: value,
                          })}
                          onClick={() => openHistoricalResult(point)}
                        >
                          {value}
                        </Button>
                      ) : (
                        value
                      ),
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

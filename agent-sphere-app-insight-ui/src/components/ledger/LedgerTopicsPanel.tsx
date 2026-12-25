import { ArrowRightOutlined } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import {
  Alert,
  Card,
  Col,
  Empty,
  Row,
  Space,
  Spin,
  Tabs,
  Typography,
  theme,
} from 'antd';
import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  getLedgerDrill,
  getLedgerTopics,
  getMetricGoals,
  type LedgerDrill,
  type LedgerKpi,
  type LedgerTopic,
  type LedgerTopicChart as LedgerTopicChartData,
  type MetricGoal,
} from '@/services/insight';
import { LedgerAbnormalChart } from './LedgerAbnormalChart';
import { LedgerBridgeRows } from './LedgerBridgeRows';
import { LedgerCapacityChart } from './LedgerCapacityChart';
import { LedgerClaimShareRows } from './LedgerClaimShareRows';
import { LedgerContribChart } from './LedgerContribChart';
import { LedgerDonut } from './LedgerDonut';
import { LedgerDrillModal } from './LedgerDrillModal';
import { LedgerFpyRankRows } from './LedgerFpyRankRows';
import { LedgerMilestoneChart } from './LedgerMilestoneChart';
import { LedgerOtifBars } from './LedgerOtifBars';
import { LedgerPriceDiffRows } from './LedgerPriceDiffRows';
import { LedgerRdPlanRows } from './LedgerRdPlanRows';
import { LedgerSignRows } from './LedgerSignRows';
import { LedgerStockChart } from './LedgerStockChart';
import { LedgerTopicChart } from './LedgerTopicChart';
import styles from './LedgerTopicsPanel.module.less';
import {
  delta,
  formatRaw,
  formatWan,
  formatWithUnit,
  isRatio,
  toneColor,
  yuanAmount,
} from './ledgerFormat';

interface Props {
  token: string;
  period: string;
}

const MUTED_FONT = 12;
const GOOD_VALUE = '#389e0d';
/** Quality amount KPIs stay in raw 元 (design), unlike large 万元 amounts elsewhere. */
const RAW_YUAN_CODES = new Set(['CLAIM_LOSS', 'REWORK_LABOR']);
/** MoM deltas shown in raw 元 (design): quality losses plus cash collections/overdue. */
const RAW_YUAN_DELTA_CODES = new Set([...RAW_YUAN_CODES, 'PAID', 'AR_OVERDUE']);
/** Chart-card subtitle keyed by chart type, mirroring the design head notes. */
const NOTE_KEY: Record<string, string> = {
  donut: 'noteDonut',
  waterfall: 'noteWaterfall',
  dualbar: 'noteDualbar',
  heatmap: 'noteHeatmap',
  contrib: 'noteContrib',
  bar: 'noteBar',
};

export function LedgerTopicsPanel({ token, period }: Props) {
  const intl = useIntl();
  // Darker card outline: antd colorBorder instead of the default colorBorderSecondary.
  const { token: themeToken } = theme.useToken();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const [topics, setTopics] = useState<LedgerTopic[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [active, setActive] = useState<string>('');
  const [drill, setDrill] = useState<LedgerDrill | null>(null);
  const [drillLoading, setDrillLoading] = useState(false);
  const [drillError, setDrillError] = useState<string | null>(null);
  const [goals, setGoals] = useState<MetricGoal[]>([]);

  useEffect(() => {
    if (!token || !period) return;
    let activeFlag = true;
    setLoading(true);
    setError(null);
    getLedgerTopics(token, period)
      .then((data) => {
        if (!activeFlag) return;
        setTopics(data);
        setActive((prev) => prev || data[0]?.key || '');
      })
      .catch((e) => {
        if (activeFlag) setError(e instanceof Error ? e.message : String(e));
      })
      .finally(() => {
        if (activeFlag) setLoading(false);
      });
    return () => {
      activeFlag = false;
    };
  }, [token, period]);

  useEffect(() => {
    setGoals([]);
    if (!token || !period) return;
    let activeFlag = true;
    getMetricGoals(token, period)
      .then((data) => {
        if (activeFlag) setGoals(data);
      })
      .catch(() => {
        // Target rows are optional; a goal load failure must not break topics.
      });
    return () => {
      activeFlag = false;
    };
  }, [token, period]);

  const goalByCode = useMemo(() => {
    const map = new Map<string, number>();
    for (const goal of goals) {
      if (goal.status === 'APPROVED' && goal.targetValue != null)
        map.set(goal.metricCode, goal.targetValue);
    }
    return map;
  }, [goals]);

  const openDrill = useCallback(
    (key: string | null, periodOverride?: string) => {
      if (!key || !token) return;
      setDrillLoading(true);
      setDrillError(null);
      setDrill(null);
      getLedgerDrill(token, key, periodOverride ?? period)
        .then(setDrill)
        .catch((e) => setDrillError(e instanceof Error ? e.message : String(e)))
        .finally(() => setDrillLoading(false));
    },
    [token, period],
  );

  const closeDrill = () => {
    setDrill(null);
    setDrillError(null);
    setDrillLoading(false);
  };

  const topic = topics.find((item) => item.key === active) ?? topics[0];

  const targetLine = (kpi: LedgerKpi) => {
    const target = goalByCode.get(kpi.code);
    if (target == null || kpi.value == null || target < 0) return null;
    const ceiling = kpi.direction === 'D';
    if (!ceiling && target <= 0) return null;
    const diff = ceiling ? kpi.value - target : target - kpi.value;
    const over = diff > 0;
    const color = over ? (ceiling ? '#d48806' : '#ff4d4f') : '#389e0d';
    // A zero ceiling is a valid policy (e.g. zero material-wait hours); skip the ratio.
    const zeroCeiling = ceiling && target === 0;
    const key = zeroCeiling
      ? over
        ? 'kpiCeilingZero'
        : 'kpiCeilingZeroMet'
      : ceiling
        ? over
          ? 'kpiCeiling'
          : 'kpiCeilingMet'
        : over
          ? 'kpiTarget'
          : 'kpiTargetMet';
    const pct = target > 0 ? ((kpi.value / target) * 100).toFixed(2) : '0';
    const ratioTarget = !ceiling && isRatio(kpi.unit);
    const ratioKey = over ? 'kpiTargetRatio' : 'kpiTargetRatioMet';
    const ratioCeiling = ceiling && isRatio(kpi.unit);
    const ceilingRatioKey = over ? 'kpiCeilingRatio' : 'kpiCeilingRatioMet';
    return (
      <div style={{ fontSize: MUTED_FONT, color, marginTop: 4 }}>
        {ratioTarget
          ? t(ratioKey, {
              target: formatRaw(target, kpi.unit),
              gap: (Math.max(0, diff) * 100).toFixed(2),
            })
          : ratioCeiling
            ? t(ceilingRatioKey, {
                target: formatRaw(target, kpi.unit),
                over: (Math.max(0, diff) * 100).toFixed(2),
              })
            : t(key, {
                target: zeroCeiling
                  ? formatWithUnit(target, kpi.unit)
                  : formatRaw(target, kpi.unit),
                gap: formatRaw(Math.max(0, diff), kpi.unit),
                over: zeroCeiling
                  ? formatWithUnit(Math.max(0, diff), kpi.unit)
                  : formatRaw(Math.max(0, diff), kpi.unit),
                pct,
              })}
      </div>
    );
  };

  /** Design MoM line: direction word plus the absolute delta with its unit. */
  const momDeltaLine = (kpi: LedgerKpi): string | null => {
    if (kpi.value == null || kpi.priorValue == null) return null;
    const diff = kpi.value - kpi.priorValue;
    if (diff === 0) return t('kpiMomFlat');
    const dir = diff > 0 ? t('momUp') : t('momDown');
    return t('kpiMomDelta', {
      dir,
      value: RAW_YUAN_DELTA_CODES.has(kpi.code)
        ? `${Math.abs(diff).toLocaleString('zh-CN', { maximumFractionDigits: 2 })}元`
        : formatWithUnit(Math.abs(diff), kpi.unit),
    });
  };

  /** Design-specific KPI sub-line: basis numbers replace the generic MoM/YoY line. */
  const basisLine = (kpi: LedgerKpi): string | null => {
    if (kpi.basisKind === 'oee')
      return t('kpiOeeBasis', {
        a: formatRaw(kpi.basisA, null),
        b: formatRaw(kpi.basisB, null),
      });
    if (kpi.basisKind === 'plan')
      return t('kpiPlanBasis', {
        a: formatRaw(kpi.basisA, null),
        b: formatRaw(kpi.basisB, null),
      });
    if (kpi.basisKind === 'bottleneck')
      return t('kpiBottleneckBasis', { name: kpi.basisName ?? '—' });
    if (kpi.basisKind === 'supplierOtif')
      return kpi.basisA != null && kpi.basisB != null
        ? t('kpiSupplierOperands', { num: kpi.basisA, den: kpi.basisB })
        : null;
    if (kpi.basisKind === 'limitation') return kpi.basisName;
    if (kpi.basisKind === 'deliveryOtif')
      return kpi.basisA != null && kpi.basisB != null
        ? t('kpiDeliveryOperands', { num: kpi.basisA, den: kpi.basisB })
        : null;
    if (kpi.basisKind === 'prior')
      return kpi.priorValue != null
        ? t('kpiPrior', { v: formatRaw(kpi.priorValue, kpi.unit) })
        : null;
    if (kpi.basisKind === 'claimFee')
      return kpi.basisA != null
        ? t('kpiClaimFee', { v: yuanAmount(kpi.basisA, 2) })
        : null;
    if (kpi.basisKind === 'fpyBasis')
      return kpi.basisA != null && kpi.basisB != null
        ? t('kpiFpyBasis', { num: kpi.basisA, den: kpi.basisB })
        : null;
    if (kpi.basisKind === 'scrapRate')
      return kpi.basisA != null
        ? t('kpiScrapRate', { pct: (kpi.basisA * 100).toFixed(2) })
        : null;
    if (kpi.basisKind === 'failCost')
      return kpi.basisA != null
        ? t('kpiFailCost', { v: yuanAmount(kpi.basisA, 2) })
        : null;
    if (kpi.basisKind === 'ar') return t('kpiArBasis');
    if (kpi.basisKind === 'overdue') return t('kpiOverdueBasis');
    if (kpi.basisKind === 'due')
      return kpi.basisA != null
        ? t('kpiDueBasis', { v: formatWan(kpi.basisA, '元') })
        : null;
    if (kpi.basisKind === 'trialConv')
      return kpi.basisA != null && kpi.basisB != null
        ? t('kpiTrialConv', {
            num: kpi.basisA,
            den: kpi.basisB,
            rate: kpi.basisC == null ? '—' : (kpi.basisC * 100).toFixed(2),
          })
        : null;
    if (kpi.basisKind === 'rdOtime')
      return kpi.basisA != null && kpi.basisB != null
        ? t('kpiRdOtime', { num: kpi.basisA, den: kpi.basisB })
        : null;
    if (kpi.basisKind === 'rdProjects') return t('kpiRdProjectsNote');
    if (kpi.basisKind === 'rdQtd') return t('kpiRdQtdNote');
    if (kpi.basisKind === 'momDelta') return momDeltaLine(kpi);
    return null;
  };

  const kpiCard = (kpi: LedgerKpi) => {
    const d = delta({
      code: kpi.code,
      name: kpi.name,
      category: '',
      value: kpi.value,
      unit: kpi.unit,
      status: kpi.status,
      priorValue: kpi.priorValue,
      target: null,
      direction: kpi.direction,
      attainment: null,
      highRisk: false,
      reason: null,
    });
    const favorable = d.tone === 'good-up' || d.tone === 'good-down';
    const planMet =
      kpi.basisKind === 'plan' && kpi.value != null && kpi.value >= 1;
    const fpyGood =
      (kpi.basisKind === 'fpyBasis' ||
        kpi.basisKind === 'trialConv' ||
        kpi.basisKind === 'rdOtime') &&
      kpi.value != null;
    const rawYuan = RAW_YUAN_CODES.has(kpi.code) && kpi.value != null;
    const basis = basisLine(kpi);
    return (
      <Card
        size="small"
        hoverable
        onClick={() => openDrill(kpi.drill)}
        style={{ height: '100%', borderColor: themeToken.colorBorder }}
        styles={{ body: { padding: 16 } }}
      >
        <Typography.Text
          type="secondary"
          style={{
            fontSize: MUTED_FONT,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 4,
          }}
        >
          {kpi.name}
          <ArrowRightOutlined
            style={{ fontSize: 12, transform: 'rotate(-45deg)' }}
          />
        </Typography.Text>
        <div
          style={{
            fontSize: 20,
            fontWeight: 600,
            margin: '6px 0',
            color: favorable || planMet || fpyGood ? GOOD_VALUE : undefined,
            fontVariantNumeric: 'tabular-nums',
          }}
        >
          {rawYuan
            ? `${yuanAmount(kpi.value, 0)}元`
            : formatWithUnit(kpi.value, kpi.unit)}
        </div>
        {kpi.basisKind === 'priceTone' && kpi.value != null ? (
          <div
            style={{
              fontSize: MUTED_FONT,
              color:
                kpi.value > 0
                  ? '#d48806'
                  : kpi.value < 0
                    ? GOOD_VALUE
                    : undefined,
            }}
          >
            {t(
              kpi.value > 0
                ? 'ppvAbove'
                : kpi.value < 0
                  ? 'ppvBelow'
                  : 'ppvFlat',
            )}
          </div>
        ) : kpi.basisKind === 'slowAmount' && kpi.basisA != null ? (
          <div style={{ fontSize: MUTED_FONT, color: '#d48806' }}>
            {t('kpiSlowAmount', { v: formatWan(kpi.basisA, '元') })}
          </div>
        ) : (
          <Typography.Text
            type="secondary"
            style={{
              fontSize: MUTED_FONT,
              color:
                kpi.basisKind === 'momDelta' ? toneColor(d.tone) : undefined,
            }}
          >
            {basis ?? t('kpiMomYoy', { mom: d.text })}
          </Typography.Text>
        )}
        {targetLine(kpi)}
      </Card>
    );
  };

  const chartNote = (c: LedgerTopicChartData): string | null => {
    if (c.type === 'compare') {
      const actual = c.groups[0]?.value;
      const target = c.groups[1]?.value;
      return actual != null && target != null
        ? t('noteCompare', { gap: ((actual - target) / 10000).toFixed(2) })
        : t('wanYuan');
    }
    if (c.note) return c.note;
    return NOTE_KEY[c.type] ? t(NOTE_KEY[c.type]) : null;
  };

  const chartBody = (c: LedgerTopicChartData) => {
    if (c.type === 'donut' || c.type === 'composedonut')
      return (
        <LedgerDonut chart={c} onSelect={(key) => openDrill(key || c.drill)} />
      );
    if (c.type === 'waterfall')
      return (
        <LedgerBridgeRows
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'contrib')
      return (
        <LedgerContribChart
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'claimshare')
      return (
        <LedgerClaimShareRows
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'fpyrank')
      return (
        <LedgerFpyRankRows
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'rdplan')
      return (
        <LedgerRdPlanRows
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'otif')
      return (
        <LedgerOtifBars
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'otifmonth')
      return (
        <LedgerOtifBars
          chart={c}
          monthMode
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'stockbar' || c.type === 'cashbar')
      return (
        <LedgerStockChart
          chart={c}
          onSelect={(key, p) => openDrill(key || c.drill, p)}
        />
      );
    if (c.type === 'sign')
      return (
        <LedgerSignRows
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'pricediff')
      return (
        <LedgerPriceDiffRows
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'oee' || c.type === 'efficiency')
      return (
        <LedgerMilestoneChart
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'capacity')
      return (
        <LedgerCapacityChart
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    if (c.type === 'abnormal')
      return (
        <LedgerAbnormalChart
          chart={c}
          onSelect={(key) => openDrill(key || c.drill)}
        />
      );
    return (
      <LedgerTopicChart
        chart={c}
        onSelect={(key, p) => openDrill(key || c.drill, p)}
      />
    );
  };

  // Mini KPI tiles reuse the hoverable Card so the hover shadow matches kpiCard.
  const miniCard = (kpi: LedgerKpi) => (
    <Card
      key={kpi.code}
      size="small"
      hoverable
      onClick={() => openDrill(kpi.drill)}
      style={{ borderColor: themeToken.colorBorder }}
      styles={{ body: { padding: '10px 14px' } }}
    >
      <Typography.Text
        type="secondary"
        style={{
          fontSize: MUTED_FONT,
          display: 'flex',
          alignItems: 'center',
          gap: 4,
        }}
      >
        {kpi.name}
        <ArrowRightOutlined
          style={{ fontSize: 12, transform: 'rotate(-45deg)' }}
        />
      </Typography.Text>
      <div
        style={{
          fontSize: 16,
          fontWeight: 600,
          marginTop: 4,
          fontVariantNumeric: 'tabular-nums',
        }}
      >
        {formatWithUnit(kpi.value, kpi.unit)}
      </div>
    </Card>
  );

  if (loading && topics.length === 0) return <Spin />;
  if (error) return <Alert type="error" showIcon message={error} />;
  if (topics.length === 0) return <Empty description={t('empty')} />;

  return (
    <Space direction="vertical" size="middle" style={{ width: '100%' }}>
      <Tabs
        activeKey={topic?.key}
        onChange={setActive}
        items={topics.map((item) => ({ key: item.key, label: item.name }))}
      />
      {topic ? (
        <Card
          size="small"
          title={t('topicHead', { period, name: topic.name })}
          styles={{ body: { padding: 16 } }}
        >
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))',
              gap: 16,
            }}
          >
            {topic.kpis.map((kpi) => (
              <div key={kpi.code}>{kpiCard(kpi)}</div>
            ))}
          </div>
          {topic.minis.length > 0 ? (
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))',
                gap: 12,
                marginTop: 12,
              }}
            >
              {topic.minis.map((kpi) => miniCard(kpi))}
            </div>
          ) : null}
          <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
            {topic.charts.map((c) => {
              const note = chartNote(c);
              return (
                <Col
                  xs={24}
                  xl={
                    c.wide ||
                    c.type === 'heatmap' ||
                    c.type === 'efficiency' ||
                    c.type === 'sign' ||
                    (c.type === 'line' && c.unit === '%')
                      ? 24
                      : 12
                  }
                  key={c.title}
                >
                  <Card
                    size="small"
                    title={
                      <div className={styles.insightChartHead}>
                        <span className={styles.insightChartTitle}>
                          {c.title}
                        </span>
                        {note ? (
                          <Typography.Text
                            type="secondary"
                            className={styles.insightChartNote}
                            style={{ fontSize: MUTED_FONT, fontWeight: 400 }}
                            title={note}
                          >
                            {note}
                          </Typography.Text>
                        ) : null}
                      </div>
                    }
                    style={{
                      height: '100%',
                      borderColor: themeToken.colorBorder,
                    }}
                    styles={{ body: { padding: 16 } }}
                  >
                    {chartBody(c)}
                  </Card>
                </Col>
              );
            })}
          </Row>
        </Card>
      ) : null}
      <LedgerDrillModal
        drill={drill}
        loading={drillLoading}
        error={drillError}
        onClose={closeDrill}
      />
    </Space>
  );
}

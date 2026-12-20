import {
  Alert,
  Button,
  Card,
  Col,
  Collapse,
  Empty,
  Row,
  Space,
  Tag,
  Typography,
} from 'antd';
import type { ReactNode } from 'react';
import { resultValue } from '@/components/MetricEvidence';
import styles from '@/pages/metrics.module.less';
import {
  BUDGET_REASON_CODES,
  buildPerformanceAttention,
  buildRevenueBreakdown,
  CORE_METRIC_CODES,
  type PerformanceBreakdownItem,
  type PerformanceMetricStatus,
  type PerformanceResultMap,
} from '@/pages/metricsModel';
import type {
  PackMetricDefinition,
  PackMetricResult,
} from '@/services/insight';

interface MetricPerformanceSummaryProps {
  period: string;
  definitions: PackMetricDefinition[];
  current: PerformanceResultMap;
  previous: PerformanceResultMap;
  onOpen: (definition: PackMetricDefinition) => void;
  t: (id: string, values?: Record<string, string | number>) => string;
}

type SummaryTranslator = MetricPerformanceSummaryProps['t'];

const CORE_CODES = [
  CORE_METRIC_CODES.REVENUE,
  CORE_METRIC_CODES.OPERATING_PROFIT,
  CORE_METRIC_CODES.GROSS_MARGIN,
  CORE_METRIC_CODES.EXPENSE_RATE,
] as const;
const DIRECT_COST_CODE = 'DIRECT_COST';
const VARIABLE_COST_CODE = 'VARIABLE_COST';
const RATIO_UNIT = 'RATIO';
const PERCENT_SCALE = 100;
const STATUS_TAG_COLOR: Record<PerformanceMetricStatus, string> = {
  COMPUTED: 'success',
  MISSING_INPUT: 'warning',
  NOT_CALCULABLE: 'warning',
  NOT_EXECUTED: 'default',
};

function formatDelta(value: number | null, unit?: string) {
  if (value == null) return '-';
  const sign = value > 0 ? '+' : '';
  if (unit === RATIO_UNIT) {
    return `${sign}${(value * PERCENT_SCALE).toFixed(2)} pp`;
  }
  return `${sign}${value.toLocaleString(undefined, {
    maximumFractionDigits: 2,
  })}`;
}

function statusLabel(status: PerformanceMetricStatus, t: SummaryTranslator) {
  const keyByStatus: Record<PerformanceMetricStatus, string> = {
    COMPUTED: 'pages.metrics.summary.status.computed',
    MISSING_INPUT: 'pages.metrics.summary.status.missing',
    NOT_CALCULABLE: 'pages.metrics.summary.status.notCalculable',
    NOT_EXECUTED: 'pages.metrics.summary.status.notExecuted',
  };
  return t(keyByStatus[status]);
}

function resultStatus(result: PackMetricResult | undefined) {
  if (!result) return 'NOT_EXECUTED' as const;
  if (result.value != null) return 'COMPUTED' as const;
  if (
    result.status === 'MISSING_INPUT' ||
    result.status === 'NOT_CALCULABLE' ||
    result.status === 'NOT_EXECUTED'
  ) {
    return result.status;
  }
  return 'NOT_CALCULABLE' as const;
}

function coreCardValue(
  result: PackMetricResult | undefined,
  t: SummaryTranslator,
) {
  return result ? resultValue(result, t) : t('pages.metrics.notExecuted');
}

function coreDefinition(
  definitions: PackMetricDefinition[],
  code: string,
): PackMetricDefinition | undefined {
  return definitions.find((item) => item.code === code);
}

function CoreMetricCard({
  definition,
  result,
  previous,
  onOpen,
  t,
}: {
  definition: PackMetricDefinition;
  result?: PackMetricResult;
  previous?: PackMetricResult;
  onOpen: (definition: PackMetricDefinition) => void;
  t: SummaryTranslator;
}) {
  const status = resultStatus(result);
  const delta =
    result?.value != null && previous?.value != null
      ? result.value - previous.value
      : null;
  const open = () => onOpen(definition);
  return (
    <Card
      className={styles.summaryCard}
      hoverable
      size="small"
      tabIndex={0}
      onClick={open}
      onKeyDown={(event) => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault();
          open();
        }
      }}
      title={definition.name}
      extra={<Tag>{definition.code}</Tag>}
    >
      <Space orientation="vertical" size="small" style={{ width: '100%' }}>
        <Typography.Title level={3} className={styles.summaryValue}>
          {coreCardValue(result, t)}
        </Typography.Title>
        <Space wrap size={[8, 4]}>
          <Tag color={STATUS_TAG_COLOR[status]}>{statusLabel(status, t)}</Tag>
          <Typography.Text type="secondary">
            {t('pages.metrics.summary.mom')}:{' '}
            {formatDelta(delta, definition.unit)}
          </Typography.Text>
        </Space>
        {result ? (
          <Typography.Text type="secondary">
            {t('pages.metrics.resultId')} #{result.id} · {result.asOf}
          </Typography.Text>
        ) : null}
        <Button
          className={styles.summaryEvidenceButton}
          type="link"
          size="small"
          onClick={(event) => {
            event.stopPropagation();
            open();
          }}
        >
          {t('pages.metrics.summary.openEvidence')}
        </Button>
      </Space>
    </Card>
  );
}

function formatBreakdownValue(
  item: PerformanceBreakdownItem,
  t: SummaryTranslator,
) {
  if (item.value != null) {
    return `${item.value.toLocaleString(undefined, {
      maximumFractionDigits: 2,
    })} ${t('common.unit.yuan')}`;
  }
  return statusLabel(item.status, t);
}

function breakdownItemLabel(code: string, t: SummaryTranslator) {
  const labels: Record<string, string> = {
    [CORE_METRIC_CODES.REVENUE]: 'pages.metrics.summary.breakdown.revenue',
    [DIRECT_COST_CODE]: 'pages.metrics.summary.breakdown.directCost',
    [VARIABLE_COST_CODE]: 'pages.metrics.summary.breakdown.variableCost',
    management_expense: 'pages.metrics.summary.breakdown.managementExpense',
    [CORE_METRIC_CODES.OPERATING_PROFIT]:
      'pages.metrics.summary.breakdown.operatingProfit',
  };
  return t(labels[code] ?? 'pages.metrics.name');
}

function BreakdownRow({
  item,
  result,
  onOpen,
  t,
}: {
  item: PerformanceBreakdownItem;
  result?: PackMetricResult;
  onOpen?: () => void;
  t: SummaryTranslator;
}) {
  return (
    <div className={styles.breakdownRow}>
      <Space orientation="vertical" size={2}>
        <Typography.Text strong>
          {breakdownItemLabel(item.code, t)}
        </Typography.Text>
        <Tag color={STATUS_TAG_COLOR[item.status]}>
          {statusLabel(item.status, t)}
        </Tag>
      </Space>
      <Space orientation="vertical" size={2} align="end">
        <Typography.Text strong>
          {formatBreakdownValue(item, t)}
        </Typography.Text>
        {result?.reason && item.value == null ? (
          <Typography.Text type="secondary">
            {t('pages.metrics.summary.breakdown.reasonPending')}
          </Typography.Text>
        ) : null}
        {onOpen && result ? (
          <Button type="link" size="small" onClick={onOpen}>
            {t('pages.metrics.summary.openEvidence')}
          </Button>
        ) : null}
      </Space>
    </div>
  );
}

function RevenueBreakdown({
  current,
  definitions,
  onOpen,
  t,
}: {
  current: PerformanceResultMap;
  definitions: PackMetricDefinition[];
  onOpen: (definition: PackMetricDefinition) => void;
  t: SummaryTranslator;
}) {
  const breakdown = buildRevenueBreakdown(current);
  const resultByCode: Record<string, PackMetricResult | undefined> = {
    [CORE_METRIC_CODES.REVENUE]: current[CORE_METRIC_CODES.REVENUE],
    [DIRECT_COST_CODE]: current[DIRECT_COST_CODE],
    [VARIABLE_COST_CODE]: current[VARIABLE_COST_CODE],
    management_expense: current[CORE_METRIC_CODES.OPERATING_PROFIT],
    [CORE_METRIC_CODES.OPERATING_PROFIT]:
      current[CORE_METRIC_CODES.OPERATING_PROFIT],
  };
  const definitionByCode: Record<string, PackMetricDefinition | undefined> = {
    [CORE_METRIC_CODES.REVENUE]: coreDefinition(
      definitions,
      CORE_METRIC_CODES.REVENUE,
    ),
    [DIRECT_COST_CODE]: coreDefinition(definitions, DIRECT_COST_CODE),
    [VARIABLE_COST_CODE]: coreDefinition(definitions, VARIABLE_COST_CODE),
    [CORE_METRIC_CODES.OPERATING_PROFIT]: coreDefinition(
      definitions,
      CORE_METRIC_CODES.OPERATING_PROFIT,
    ),
  };
  const formulaValues = breakdown.items.map((item) =>
    formatBreakdownValue(item, t),
  );
  const reconcileAlert: ReactNode =
    breakdown.reconciled === true ? (
      <Alert
        className={styles.summaryAlert}
        type="success"
        showIcon
        title={t('pages.metrics.summary.breakdown.reconciled')}
      />
    ) : breakdown.reconciled === false ? (
      <Alert
        className={styles.summaryAlert}
        type="warning"
        showIcon
        title={t('pages.metrics.summary.breakdown.notReconciled')}
      />
    ) : (
      <Alert
        className={styles.summaryAlert}
        type="warning"
        showIcon
        title={t('pages.metrics.summary.breakdown.incomplete')}
      />
    );
  return (
    <Card
      className={styles.summarySection}
      size="small"
      title={t('pages.metrics.summary.breakdown.title')}
    >
      <Space orientation="vertical" size="middle" style={{ width: '100%' }}>
        <div className={styles.breakdownList}>
          {breakdown.items.map((item) => {
            const result = resultByCode[item.code];
            const definition = definitionByCode[item.code];
            return (
              <BreakdownRow
                key={item.code}
                item={item}
                result={result}
                onOpen={definition ? () => onOpen(definition) : undefined}
                t={t}
              />
            );
          })}
        </div>
        <Typography.Text type="secondary">
          {t('pages.metrics.summary.breakdown.formula', {
            revenue: formulaValues[0],
            directCost: formulaValues[1],
            variableCost: formulaValues[2],
            managementExpense: formulaValues[3],
            operatingProfit: formulaValues[4],
          })}
        </Typography.Text>
        {reconcileAlert}
      </Space>
    </Card>
  );
}

function AttentionPanel({
  current,
  previous,
  definitions,
  onOpen,
  t,
}: {
  current: PerformanceResultMap;
  previous: PerformanceResultMap;
  definitions: PackMetricDefinition[];
  onOpen: (definition: PackMetricDefinition) => void;
  t: SummaryTranslator;
}) {
  const attention = buildPerformanceAttention(current, previous);
  const names = new Map(definitions.map((item) => [item.code, item.name]));
  const outcomeLabels: Record<string, string> = {
    TARGET_DEVIATION: 'pages.metrics.summary.attention.deviation',
    TARGET_MET: 'pages.metrics.summary.attention.met',
    REAL_ZERO: 'pages.metrics.summary.attention.realZero',
    MISSING: 'pages.metrics.summary.attention.missing',
    TARGET_CONFLICT: 'pages.metrics.budget.targetConflict',
    TARGET_NON_POSITIVE: 'pages.metrics.budget.targetNonPositive',
    NOT_CALCULABLE: 'pages.metrics.summary.attention.notCalculable',
    NOT_EXECUTED: 'pages.metrics.summary.attention.notExecuted',
  };
  const outcomeColors: Record<string, string> = {
    TARGET_DEVIATION: 'warning',
    TARGET_MET: 'success',
    REAL_ZERO: 'warning',
    MISSING: 'warning',
    TARGET_CONFLICT: 'warning',
    TARGET_NON_POSITIVE: 'warning',
    NOT_CALCULABLE: 'warning',
    NOT_EXECUTED: 'default',
  };
  return (
    <Card
      className={styles.summarySection}
      size="small"
      title={t('pages.metrics.summary.attention.title')}
    >
      {!attention.length ? (
        <Empty
          image={Empty.PRESENTED_IMAGE_SIMPLE}
          description={t('pages.metrics.summary.attention.empty')}
        />
      ) : (
        <Collapse
          ghost
          items={attention.map((item) => {
            const metric = item.metric;
            const name =
              names.get(item.metricCode) ??
              t('pages.metrics.summary.attention.metric');
            const outcome = item.outcome;
            const detail = [
              outcome.actual == null
                ? t('pages.metrics.summary.attention.actualUnavailable')
                : t('pages.metrics.summary.attention.actual', {
                    value: `${outcome.actual.toLocaleString()} ${t(
                      'common.unit.yuan',
                    )}`,
                  }),
              outcome.target == null
                ? t('pages.metrics.summary.attention.targetUnavailable')
                : t('pages.metrics.summary.attention.target', {
                    value: `${outcome.target.toLocaleString()} ${t(
                      'common.unit.yuan',
                    )}`,
                  }),
              outcome.attainment == null
                ? null
                : t('pages.metrics.summary.attention.attainment', {
                    value: `${(outcome.attainment * PERCENT_SCALE).toFixed(2)}%`,
                  }),
            ].filter(Boolean) as string[];
            const definition = coreDefinition(definitions, item.metricCode);
            const outcomeLabel =
              outcome.kind === 'MISSING'
                ? t(
                    outcome.reason === BUDGET_REASON_CODES.MISSING
                      ? 'pages.metrics.budget.missing'
                      : 'pages.metrics.budget.targetMissing',
                  )
                : t(outcomeLabels[outcome.kind]);
            return {
              key: item.metricCode,
              label: (
                <Space wrap>
                  <Typography.Text strong>{name}</Typography.Text>
                  <Tag color={outcomeColors[outcome.kind]}>{outcomeLabel}</Tag>
                  <Typography.Text type="secondary">
                    {t('pages.metrics.summary.mom')}:{' '}
                    {formatDelta(item.delta, metric?.unit ?? undefined)}
                  </Typography.Text>
                </Space>
              ),
              children: (
                <Space orientation="vertical" size="small">
                  <Typography.Text type="secondary">
                    {detail.join(' · ')}
                  </Typography.Text>
                  {definition && metric ? (
                    <Button
                      type="link"
                      size="small"
                      onClick={() => onOpen(definition)}
                    >
                      {t('pages.metrics.summary.openEvidence')}
                    </Button>
                  ) : null}
                </Space>
              ),
            };
          })}
        />
      )}
    </Card>
  );
}

export function MetricPerformanceSummary({
  period,
  definitions,
  current,
  previous,
  onOpen,
  t,
}: MetricPerformanceSummaryProps) {
  const coreDefinitions = CORE_CODES.map((code) =>
    coreDefinition(definitions, code),
  ).filter((item): item is PackMetricDefinition => Boolean(item));
  if (coreDefinitions.length !== CORE_CODES.length) return null;
  return (
    <section
      className={styles.summary}
      aria-label={t('pages.metrics.summary.title')}
    >
      <Space orientation="vertical" size="middle" style={{ width: '100%' }}>
        <div>
          <Typography.Title level={3} className={styles.summaryTitle}>
            {t('pages.metrics.summary.title')}
          </Typography.Title>
          <Typography.Text type="secondary">
            {t('pages.metrics.summary.period', { period })}
          </Typography.Text>
        </div>
        <Row gutter={[16, 16]}>
          {coreDefinitions.map((definition) => (
            <Col key={definition.code} xs={24} sm={12} xl={6}>
              <CoreMetricCard
                definition={definition}
                result={current[definition.code]}
                previous={previous[definition.code]}
                onOpen={onOpen}
                t={t}
              />
            </Col>
          ))}
        </Row>
        <Row gutter={[16, 16]}>
          <Col xs={24} xl={14}>
            <RevenueBreakdown
              current={current}
              definitions={definitions}
              onOpen={onOpen}
              t={t}
            />
          </Col>
          <Col xs={24} xl={10}>
            <AttentionPanel
              current={current}
              previous={previous}
              definitions={definitions}
              onOpen={onOpen}
              t={t}
            />
          </Col>
        </Row>
      </Space>
    </section>
  );
}

import { LineChartOutlined } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Col,
  Empty,
  Grid,
  Modal,
  Row,
  Segmented,
  Space,
  Spin,
  Table,
  Tag,
  Typography,
  theme,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  getLedgerOverview,
  getLedgerSeries,
  type LedgerCard,
  type LedgerOverview,
  type LedgerSeries,
} from '@/services/insight';
import { CODE, CoreViz, RatioViz } from './LedgerCardViz';
import { LedgerTrend } from './LedgerTrend';
import {
  attainmentLabel,
  delta,
  formatRaw,
  formatValue,
  formatWan,
  isRatio,
  type Tone,
  toneColor,
  yoyDelta,
} from './ledgerFormat';

interface Props {
  token: string;
  period: string;
}

const WINDOWS = [3, 6, 12];
/** Accent dots for ratio cards, mirroring the design mockup palette. */
const RATIO_DOTS = ['#52c41a', '#722ed1', '#faad14', '#1677ff'];
/** Overview-only short labels from the design mockup; the library keeps JSON names. */
const OVERVIEW_NAME_KEYS: Record<string, string> = {
  [CODE.overdue]: 'nameOverdue',
  [CODE.otif]: 'nameOtif',
  [CODE.invTurn]: 'nameInventory',
};
const MAIN_COL_FLEX = '1 1 0';
const SIDE_COL_FLEX = '0 0 300px';
const METRIC_CARD_MIN_HEIGHT = 200;
const SELECTED_RING = '0 0 0 2px rgba(5,145,255,0.1)';
const MUTED_FONT = 12;

/** Value twelve months before the business month, read from a metric series. */
function priorYearValue(
  series: LedgerSeries | null,
  period: string,
): number | null {
  if (!series || !period) return null;
  const [year, month] = period.split('-').map(Number);
  if (!year || !month) return null;
  const target = `${year - 1}-${String(month).padStart(2, '0')}`;
  return series.points.find((point) => point.period === target)?.value ?? null;
}

/** Absolute gap to target (amounts in 万元, ratios in points) with semantic tone. */
function gapDelta(card: LedgerCard): { text: string; tone: Tone } {
  if (card.value == null || card.target == null)
    return { text: '—', tone: 'muted' };
  const diff = card.value - card.target;
  const sign = diff >= 0 ? '+' : '';
  const text = isRatio(card.unit)
    ? `${sign}${(diff * 100).toFixed(2)} 点`
    : `${sign}${formatRaw(diff, card.unit)}`;
  return { text, tone: delta({ ...card, priorValue: card.target }).tone };
}

interface CompareRowProps {
  label: string;
  value: string;
  deltaText: string;
  tone: Tone;
  borderColor: string;
}

/** One label / value / delta row used in comparison panels and ratio cards. */
function CompareRow({
  label,
  value,
  deltaText,
  tone,
  borderColor,
}: CompareRowProps) {
  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        flexWrap: 'wrap',
        gap: 8,
        rowGap: 2,
        padding: '9px 0',
        borderBottom: `1px solid ${borderColor}`,
        fontSize: MUTED_FONT,
      }}
    >
      <Typography.Text
        type="secondary"
        style={{ fontSize: MUTED_FONT, flex: 'none' }}
      >
        {label}
      </Typography.Text>
      <Typography.Text
        style={{
          flex: 1,
          fontWeight: 600,
          fontVariantNumeric: 'tabular-nums',
          fontSize: MUTED_FONT,
          whiteSpace: 'nowrap',
        }}
      >
        {value}
      </Typography.Text>
      <Typography.Text
        style={{
          color: toneColor(tone),
          fontSize: MUTED_FONT,
          whiteSpace: 'nowrap',
        }}
      >
        {deltaText}
      </Typography.Text>
    </div>
  );
}

export function LedgerOverviewPanel({ token, period }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.overview.${key}` }, values);
  const displayName = (card: LedgerCard): string => {
    const key = OVERVIEW_NAME_KEYS[card.code];
    return key ? t(key) : card.name;
  };
  const { token: themeToken } = theme.useToken();
  const screens = Grid.useBreakpoint();
  // xl and up: five equal columns filling the row, like the design grid c5.
  const wide = screens.xl ?? false;
  const [overview, setOverview] = useState<LedgerOverview | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [selected, setSelected] = useState<string>(CODE.rev);
  const [range, setRange] = useState<number>(12);
  const [series, setSeries] = useState<LedgerSeries | null>(null);
  const [ratioModal, setRatioModal] = useState<LedgerCard | null>(null);

  useEffect(() => {
    if (!token || !period) return;
    let active = true;
    setLoading(true);
    setError(null);
    getLedgerOverview(token, period)
      .then((data) => {
        if (active) setOverview(data);
      })
      .catch((e) => {
        if (active) setError(e instanceof Error ? e.message : String(e));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [token, period]);

  const loadSeries = useCallback(
    (code: string) => {
      if (!token) return;
      getLedgerSeries(token, code)
        .then(setSeries)
        .catch(() => setSeries(null));
    },
    [token],
  );

  useEffect(() => {
    loadSeries(selected);
  }, [selected, loadSeries, overview]);

  // Year-over-year reference for ratio cards, read from each ratio's series.
  const [ratioSeries, setRatioSeries] = useState<Record<string, LedgerSeries>>(
    {},
  );
  useEffect(() => {
    if (!token || !overview?.ratios?.length) return;
    let active = true;
    for (const card of overview.ratios) {
      getLedgerSeries(token, card.code)
        .then((data) => {
          if (active)
            setRatioSeries((prev) => ({ ...prev, [card.code]: data }));
        })
        .catch(() => {});
    }
    return () => {
      active = false;
    };
  }, [token, overview]);

  const core = overview?.core ?? [];
  const ratios = overview?.ratios ?? [];
  const selectedCard = core.find((c) => c.code === selected) ?? core[0];
  const selectedPriorYear = priorYearValue(series, period);
  const selectedYoy = selectedCard
    ? yoyDelta(
        selectedCard.value,
        selectedPriorYear,
        selectedCard.unit,
        selectedCard.direction,
      )
    : null;
  const selectedTargetGap = selectedCard ? gapDelta(selectedCard) : null;

  const otifText = (card: LedgerCard): string =>
    t('otifSub', {
      met: Number(card.numerator),
      total: Number(card.denominator),
      miss: Number(card.denominator) - Number(card.numerator),
    });

  /** Secondary line: attainment plus gap, or prior-period reference. */
  const subLine = (card: LedgerCard): string | null => {
    if (
      card.code === CODE.paid &&
      card.recent?.length &&
      card.value != null &&
      card.priorValue != null
    ) {
      const diff = card.priorValue - card.value;
      const v = formatWan(Math.abs(diff), card.unit);
      return `${t('last6')} · ${diff >= 0 ? t('less', { v }) : t('more', { v })}`;
    }
    if (
      card.code === CODE.otif &&
      card.numerator != null &&
      card.denominator != null &&
      card.denominator > 0
    ) {
      return otifText(card);
    }
    // Operating profit shows a prior-month reference, mirroring the design card.
    if (
      card.code === CODE.op &&
      card.priorValue != null &&
      card.value != null
    ) {
      const diff = card.priorValue - card.value;
      const v = formatWan(Math.abs(diff), card.unit);
      return `${t('prior', { v: formatWan(card.priorValue, card.unit) })} · ${
        diff >= 0 ? t('lessShort', { v }) : t('moreShort', { v })
      }`;
    }
    if (card.target != null && card.attainment != null) {
      if (card.direction === 'D') {
        const over =
          card.value == null
            ? '—'
            : formatWan(Math.max(0, card.value - card.target), card.unit);
        return `${t('ceiling')} ${formatWan(card.target, card.unit)} · ${t('over', { v: over })}`;
      }
      const gap =
        card.value == null
          ? '—'
          : isRatio(card.unit)
            ? `${(Math.max(0, card.target - card.value) * 100).toFixed(2)}%`
            : formatWan(Math.max(0, card.target - card.value), card.unit);
      return `${attainmentLabel(card)} · ${t('gap', { v: gap })}`;
    }
    if (card.priorValue != null)
      return t('prior', { v: formatWan(card.priorValue, card.unit) });
    return null;
  };

  const renderCard = (card: LedgerCard, active: boolean) => {
    const d = delta(card);
    const sub = subLine(card);
    return (
      <Card
        size="small"
        hoverable
        onClick={() => setSelected(card.code)}
        style={{
          borderColor: active
            ? themeToken.colorPrimary
            : themeToken.colorBorder,
          boxShadow: active ? SELECTED_RING : undefined,
          height: '100%',
        }}
        styles={{
          body: {
            padding: 16,
            minHeight: METRIC_CARD_MIN_HEIGHT,
            display: 'flex',
            flexDirection: 'column',
            height: '100%',
          },
        }}
      >
        <Typography.Text type="secondary" style={{ fontSize: MUTED_FONT }}>
          {displayName(card)}
        </Typography.Text>
        <div
          style={{
            fontSize: 24,
            fontWeight: 600,
            margin: '6px 0 10px',
            fontVariantNumeric: 'tabular-nums',
          }}
        >
          {formatValue(card.value, card.unit)}
        </div>
        <div
          style={{
            height: 36,
            display: 'flex',
            alignItems: 'center',
            marginBottom: 10,
          }}
        >
          <CoreViz card={card} />
        </div>
        {sub ? (
          <Typography.Text type="secondary" style={{ fontSize: MUTED_FONT }}>
            {sub}
          </Typography.Text>
        ) : null}
        <div style={{ marginTop: 'auto', paddingTop: 6 }}>
          <Typography.Text type="secondary" style={{ fontSize: MUTED_FONT }}>
            {t('mom')}{' '}
          </Typography.Text>
          <Typography.Text
            style={{ color: toneColor(d.tone), fontSize: MUTED_FONT }}
          >
            {d.text}
          </Typography.Text>
        </div>
      </Card>
    );
  };

  if (loading && !overview) return <Spin />;
  if (error)
    return (
      <Alert
        type="error"
        showIcon
        message={error}
        action={
          <Button type="link" size="small" onClick={() => loadSeries(selected)}>
            {t('retry')}
          </Button>
        }
      />
    );
  if (!overview || core.length === 0) return <Empty description={t('empty')} />;

  const sd = selectedCard ? delta(selectedCard) : null;
  const footTag =
    selectedCard == null
      ? null
      : selectedCard.highRisk &&
          selectedCard.value != null &&
          selectedCard.target != null
        ? `${t('overLimit', { v: formatRaw(Math.max(0, selectedCard.value - selectedCard.target), selectedCard.unit) })} · ${t('highRiskNote')}`
        : selectedCard.code === CODE.otif &&
            selectedCard.numerator != null &&
            selectedCard.denominator != null
          ? otifText(selectedCard)
          : attainmentLabel(selectedCard);
  const mainCol = wide
    ? { flex: MAIN_COL_FLEX, style: { minWidth: 0 } }
    : { span: 24 };
  const sideCol = wide ? { flex: SIDE_COL_FLEX } : { span: 24 };
  return (
    <Space direction="vertical" size="middle" style={{ width: '100%' }}>
      <Card
        size="small"
        title={
          <Space size={8} wrap>
            <LineChartOutlined style={{ color: themeToken.colorPrimary }} />
            <span>{t('coreTitle')}</span>
            <Typography.Text
              type="secondary"
              style={{ fontWeight: 400, fontSize: MUTED_FONT }}
            >
              {period} / {t('amountUnit')}
            </Typography.Text>
          </Space>
        }
      >
        <Row gutter={[16, 16]}>
          {core.map((card) => (
            <Col
              key={card.code}
              {...(wide
                ? { flex: MAIN_COL_FLEX, style: { minWidth: 0 } }
                : { xs: 24, sm: 12, lg: 8 })}
            >
              {renderCard(card, card.code === selected)}
            </Col>
          ))}
        </Row>

        <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
          <Col {...mainCol}>
            <div
              style={{
                display: 'flex',
                alignItems: 'baseline',
                gap: 10,
                marginBottom: 10,
                flexWrap: 'wrap',
              }}
            >
              <Typography.Text strong>
                {t('trendTitle', {
                  name: selectedCard ? displayName(selectedCard) : selected,
                })}
              </Typography.Text>
              <Typography.Text
                type="secondary"
                style={{ fontSize: MUTED_FONT }}
              >
                {period} ·{' '}
                {formatValue(
                  selectedCard?.value ?? null,
                  selectedCard?.unit ?? null,
                )}
              </Typography.Text>
              <Segmented
                size="small"
                style={{ marginLeft: 'auto' }}
                value={range}
                onChange={(v) => setRange(Number(v))}
                options={WINDOWS.map((w) => ({
                  label: t('window', { n: w }),
                  value: w,
                }))}
              />
            </div>
            <LedgerTrend
              series={series}
              range={range}
              target={selectedCard?.target ?? null}
              unit={selectedCard?.unit ?? null}
              direction={selectedCard?.direction ?? null}
            />
          </Col>
          <Col {...sideCol}>
            <Card
              size="small"
              title={t('comparisonTitle')}
              style={{ borderColor: themeToken.colorBorder }}
              styles={{ body: { padding: '8px 16px' } }}
            >
              <CompareRow
                label={t('mom')}
                value={formatWan(
                  selectedCard?.priorValue ?? null,
                  selectedCard?.unit ?? null,
                )}
                deltaText={sd?.text ?? '—'}
                tone={sd?.tone ?? 'muted'}
                borderColor={themeToken.colorBorderSecondary}
              />
              <CompareRow
                label={t('yoy')}
                value={formatWan(selectedPriorYear, selectedCard?.unit ?? null)}
                deltaText={selectedYoy?.text ?? '—'}
                tone={selectedYoy?.tone ?? 'muted'}
                borderColor={themeToken.colorBorderSecondary}
              />
              <CompareRow
                label={
                  selectedCard?.direction === 'D' ? t('ceiling') : t('target')
                }
                value={
                  selectedCard?.target == null
                    ? t('unset')
                    : formatWan(selectedCard.target, selectedCard.unit)
                }
                deltaText={selectedTargetGap?.text ?? '—'}
                tone={selectedTargetGap?.tone ?? 'muted'}
                borderColor={themeToken.colorBorderSecondary}
              />
              {footTag ? (
                <div style={{ padding: '12px 0 4px' }}>
                  <Tag
                    color={selectedCard?.highRisk ? 'red' : 'blue'}
                    style={{
                      whiteSpace: 'normal',
                      lineHeight: '18px',
                      paddingBlock: 2,
                    }}
                  >
                    {footTag}
                  </Tag>
                </div>
              ) : null}
            </Card>
          </Col>
        </Row>

        <Typography.Paragraph
          type="secondary"
          style={{ fontSize: MUTED_FONT, margin: '12px 0 0', lineHeight: 1.7 }}
        >
          {t('footnote')}
        </Typography.Paragraph>
      </Card>

      <Space size={12}>
        <Typography.Text strong style={{ fontSize: themeToken.fontSizeLG }}>
          {t('ratioTitle')}
        </Typography.Text>
        <Typography.Text type="secondary" style={{ fontSize: MUTED_FONT }}>
          {t('ringNote')}
        </Typography.Text>
      </Space>
      <Row gutter={[16, 16]}>
        {ratios.map((card, index) => {
          const d = delta(card);
          const targetDelta =
            card.target != null && card.value != null
              ? delta({ ...card, priorValue: card.target })
              : null;
          const priorYear = priorYearValue(
            ratioSeries[card.code] ?? null,
            period,
          );
          const ry = yoyDelta(card.value, priorYear, card.unit, card.direction);
          return (
            <Col xs={24} sm={12} xl={6} key={card.code}>
              <Card
                size="small"
                hoverable
                onClick={() => setRatioModal(card)}
                style={{ height: '100%', borderColor: themeToken.colorBorder }}
                styles={{ body: { padding: 16 } }}
              >
                <div
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 6,
                    fontSize: MUTED_FONT,
                  }}
                >
                  <span
                    style={{
                      width: 8,
                      height: 8,
                      borderRadius: '50%',
                      background: RATIO_DOTS[index % RATIO_DOTS.length],
                      flex: 'none',
                    }}
                  />
                  <Typography.Text
                    type="secondary"
                    style={{ fontSize: MUTED_FONT }}
                  >
                    {displayName(card)}
                  </Typography.Text>
                </div>
                <div
                  style={{
                    height: 78,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    margin: '8px 0',
                  }}
                >
                  <RatioViz card={card} period={period} />
                </div>
                <div
                  style={{
                    fontSize: 22,
                    fontWeight: 600,
                    marginBottom: 8,
                    fontVariantNumeric: 'tabular-nums',
                  }}
                >
                  {formatValue(card.value, card.unit)}
                </div>
                <CompareRow
                  label={t('mom')}
                  value={formatRaw(card.priorValue, card.unit)}
                  deltaText={d.text}
                  tone={d.tone}
                  borderColor={themeToken.colorBorderSecondary}
                />
                <CompareRow
                  label={t('yoy')}
                  value={formatRaw(priorYear, card.unit)}
                  deltaText={ry.text}
                  tone={ry.tone}
                  borderColor={themeToken.colorBorderSecondary}
                />
                <CompareRow
                  label={card.direction === 'D' ? t('ceiling') : t('target')}
                  value={
                    card.target == null
                      ? t('unset')
                      : formatRaw(card.target, card.unit)
                  }
                  deltaText={targetDelta?.text ?? '—'}
                  tone={targetDelta?.tone ?? 'muted'}
                  borderColor={themeToken.colorBorderSecondary}
                />
              </Card>
            </Col>
          );
        })}
      </Row>
      <Typography.Paragraph
        type="secondary"
        style={{ fontSize: MUTED_FONT, margin: 0, lineHeight: 1.7 }}
      >
        {t('ratioFootnote')}
      </Typography.Paragraph>

      <Modal
        open={ratioModal != null}
        title={ratioModal ? `${period} · ${displayName(ratioModal)}` : ''}
        footer={null}
        onCancel={() => setRatioModal(null)}
        width={600}
      >
        {ratioModal ? (
          <Table
            size="small"
            pagination={false}
            rowKey="period"
            dataSource={[
              { period: t('priorMonth'), value: ratioModal.priorValue },
              { period, value: ratioModal.value },
            ]}
            columns={[
              { title: t('month'), dataIndex: 'period' },
              {
                title: displayName(ratioModal),
                dataIndex: 'value',
                render: (v: number | null) => formatValue(v, ratioModal.unit),
              },
            ]}
          />
        ) : null}
      </Modal>
    </Space>
  );
}

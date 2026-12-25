import { useIntl } from '@umijs/max';
import { Progress, theme } from 'antd';
import type { LedgerCard } from '@/services/insight';
import {
  DoubleRing,
  DualBar,
  MarkedProgress,
  MiniBars,
  TickBar,
} from './LedgerMiniViz';
import { daysInMonth, formatRaw, priorPeriod } from './ledgerFormat';

/** Frozen metric codes driving per-card visualizations (API values, do not rename). */
export const CODE = {
  rev: 'REV',
  op: 'OP',
  paid: 'PAID',
  overdue: 'AR_OVERDUE',
  otif: 'DUE_LINE_OTIF',
  opRate: 'OP_RATE',
  collectionRatio: 'COLLECTION_RATIO',
  overdueRate: 'OVERDUE_RATE',
  invTurn: 'ledger-9',
} as const;

const OP_CURRENT = '#13c2c2';
const PRIOR_BAR = '#91caff';
const OVERDUE_BAR = '#52c41a';
const COLLECTION_PRIOR = '#d3adf7';
const COLLECTION_CURRENT = '#722ed1';
const RING_GREEN = '#52c41a';
const RING_GREEN_LIGHT = '#b7eb8f';
const RING_GOLD = '#faad14';
const RING_GOLD_LIGHT = '#ffe58f';
const DOT_LABEL_WIDTH = 44;
const INVENTORY_LABEL_WIDTH = 96;

function useLabels() {
  const intl = useIntl();
  return (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.overview.${key}` }, values);
}

/** Design-mockup visualization for one core metric card. */
export function CoreViz({ card }: { card: LedgerCard }) {
  const t = useLabels();
  const { token } = theme.useToken();
  const track = token.colorFillSecondary;
  const dual = (
    <DualBar
      rows={[
        { label: t('priorMonth'), value: card.priorValue, color: PRIOR_BAR },
        { label: t('currentMonth'), value: card.value, color: OP_CURRENT },
      ]}
      trackColor={track}
    />
  );
  switch (card.code) {
    case CODE.rev: {
      if (card.attainment == null) return dual;
      return (
        <MarkedProgress
          barPercent={card.attainment * 100}
          barColor={token.colorPrimary}
          trackColor={track}
        />
      );
    }
    case CODE.op:
      return dual;
    case CODE.paid:
      return card.recent?.length ? <MiniBars values={card.recent} /> : dual;
    case CODE.overdue: {
      if (card.value == null || card.target == null || card.value <= 0)
        return dual;
      const capShare = (card.target / card.value) * 100;
      return (
        <MarkedProgress
          striped
          barPercent={capShare}
          markPercent={capShare}
          barColor={OVERDUE_BAR}
          markColor={token.colorText}
          trackColor={track}
        />
      );
    }
    case CODE.otif: {
      if (card.numerator == null || !card.denominator) return dual;
      return (
        <TickBar
          met={Number(card.numerator)}
          total={Number(card.denominator)}
        />
      );
    }
    default:
      return card.target != null && card.attainment != null ? (
        <Progress
          percent={Math.min(100, Math.round(card.attainment * 100))}
          strokeWidth={8}
          showInfo={false}
          strokeColor={
            card.direction === 'D' ? token.colorWarning : token.colorPrimary
          }
          style={{ width: '100%' }}
        />
      ) : (
        dual
      );
  }
}

/** Design-mockup visualization for one ratio card (rings or dual bars). */
export function RatioViz({
  card,
  period,
}: {
  card: LedgerCard;
  period: string;
}) {
  const t = useLabels();
  const { token } = theme.useToken();
  const track = token.colorFillSecondary;
  switch (card.code) {
    case CODE.opRate:
      return (
        <DoubleRing
          outer={card.value}
          inner={card.priorValue}
          outerColor={RING_GREEN}
          innerColor={RING_GREEN_LIGHT}
        />
      );
    case CODE.overdueRate:
      return (
        <DoubleRing
          outer={card.value}
          inner={card.priorValue}
          outerColor={RING_GOLD}
          innerColor={RING_GOLD_LIGHT}
        />
      );
    case CODE.collectionRatio:
      return (
        <DualBar
          rows={[
            {
              label: t('priorMonth'),
              value: card.priorValue,
              color: COLLECTION_PRIOR,
              dot: COLLECTION_PRIOR,
            },
            {
              label: t('currentMonth'),
              value: card.value,
              color: COLLECTION_CURRENT,
              dot: COLLECTION_CURRENT,
            },
          ]}
          trackColor={track}
          labelWidth={DOT_LABEL_WIDTH}
        />
      );
    case CODE.invTurn: {
      const current =
        card.numerator == null ? null : card.numerator / daysInMonth(period);
      const prior =
        card.priorNumerator == null
          ? null
          : card.priorNumerator / daysInMonth(priorPeriod(period));
      return (
        <DualBar
          rows={[
            {
              label: t('priorInventory', { v: formatRaw(prior, '元') }),
              value: prior,
              color: PRIOR_BAR,
            },
            {
              label: t('currentInventory', { v: formatRaw(current, '元') }),
              value: current,
              color: token.colorPrimary,
            },
          ]}
          trackColor={track}
          labelWidth={INVENTORY_LABEL_WIDTH}
        />
      );
    }
    default:
      return (
        <DualBar
          rows={[
            {
              label: t('priorMonth'),
              value: card.priorValue,
              color: PRIOR_BAR,
            },
            {
              label: t('currentMonth'),
              value: card.value,
              color: token.colorPrimary,
            },
          ]}
          trackColor={track}
        />
      );
  }
}

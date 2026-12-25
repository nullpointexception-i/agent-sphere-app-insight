import { StarFilled, StarOutlined } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Col,
  Empty,
  Input,
  Pagination,
  Row,
  Select,
  Space,
  Tag,
  Typography,
  theme,
} from 'antd';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  addMetricFavorite,
  getLedgerLibrary,
  type LedgerLibraryItem,
  removeMetricFavorite,
} from '@/services/insight';
import { DualBar, MarkedProgress, MiniRing } from './LedgerMiniViz';
import {
  departmentLabelKey,
  LIBRARY_CATEGORIES,
  LIBRARY_DEPARTMENTS,
} from './ledgerCatalog';
import {
  delta,
  formatRaw,
  formatWithUnit,
  isRatio,
  toneColor,
} from './ledgerFormat';

interface Props {
  token: string;
  period: string;
}

const TARGET_COLOR: Record<string, string> = {
  MET: 'green',
  UNMET: 'red',
  PENDING: 'default',
  UNSET: 'default',
  CONFLICT: 'orange',
};
const PRIOR_BAR = '#91caff';
const CURRENT_BAR = '#13c2c2';
const CEILING_BAR = '#52c41a';
const MUTED_FONT = 12;
const PAGE_SIZE = 20;
// Minimum list-row width: fixed columns (180+180+160+240) + min viz width (160)
// + four 16px gaps + 8px horizontal row padding. Below this the list scrolls horizontally.
const LIST_MIN_WIDTH = 992;

/** Design mini visualization derived from the frozen result and formal target. */
function LibViz({ item }: { item: LedgerLibraryItem }) {
  const intl = useIntl();
  const { token } = theme.useToken();
  const track = token.colorFillSecondary;
  const label = (key: string) =>
    intl.formatMessage({ id: `pages.metrics.overview.${key}` });
  if (item.value == null) return null;
  if (isRatio(item.unit) && item.target == null)
    return <MiniRing ratio={item.value} />;
  if (item.direction === 'D' && item.target != null && item.value > 0) {
    const cap = Math.min(100, (item.target / item.value) * 100);
    return (
      <MarkedProgress
        striped
        barPercent={cap}
        markPercent={cap}
        barColor={CEILING_BAR}
        markColor={token.colorText}
        trackColor={track}
      />
    );
  }
  if (item.attainment != null && item.target != null) {
    return (
      <MarkedProgress
        barPercent={item.attainment * 100}
        markPercent={100}
        barColor={token.colorPrimary}
        trackColor={track}
      />
    );
  }
  if (item.priorValue != null) {
    return (
      <DualBar
        rows={[
          {
            label: label('priorMonth'),
            value: item.priorValue,
            color: PRIOR_BAR,
          },
          {
            label: label('currentMonth'),
            value: item.value,
            color: CURRENT_BAR,
          },
        ]}
        trackColor={track}
      />
    );
  }
  return null;
}

export function LedgerLibraryPanel({ token, period }: Props) {
  const intl = useIntl();
  // Darker card outline: antd colorBorder instead of the default colorBorderSecondary.
  const { token: themeToken } = theme.useToken();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.library.${key}` }, values);
  const [items, setItems] = useState<LedgerLibraryItem[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [department, setDepartment] = useState('');
  const [category, setCategory] = useState('');
  const [favorite, setFavorite] = useState('all');
  const [view, setView] = useState<'card' | 'list'>('card');
  const [page, setPage] = useState(1);

  // Ignore out-of-order responses so a stale period never overwrites fresh data.
  const requestId = useRef(0);
  const load = useCallback(() => {
    if (!token || !period) return;
    const id = ++requestId.current;
    getLedgerLibrary(token, period, { query, department, category, favorite })
      .then((data) => {
        if (id !== requestId.current) return;
        setItems(data);
        setError(null);
      })
      .catch((e) => {
        if (id !== requestId.current) return;
        setError(e instanceof Error ? e.message : String(e));
      });
  }, [token, period, query, department, category, favorite]);

  useEffect(() => {
    load();
  }, [load]);

  const favCount = useMemo(
    () => items.filter((i) => i.favorite).length,
    [items],
  );

  const toggleFavorite = async (item: LedgerLibraryItem) => {
    if (item.favorite) await removeMetricFavorite(token, item.code);
    else await addMetricFavorite(token, item.code);
    load();
  };

  const resetFilters = () => {
    setQuery('');
    setDepartment('');
    setCategory('');
    setFavorite('all');
  };

  const star = (item: LedgerLibraryItem) => (
    <Button
      type="text"
      size="small"
      aria-label={t('favorites')}
      icon={
        item.favorite ? (
          <StarFilled style={{ color: '#faad14' }} />
        ) : (
          <StarOutlined />
        )
      }
      onClick={(e) => {
        e.stopPropagation();
        void toggleFavorite(item);
      }}
    />
  );

  /** Sub-line: ceiling overage, attainment gap, or prior-month reference. */
  const subLine = (item: LedgerLibraryItem): string | null => {
    if (item.value == null) return null;
    if (item.target != null && item.attainment != null) {
      if (item.direction === 'D') {
        return t('subCeiling', {
          target: formatRaw(item.target, item.unit),
          over: formatRaw(Math.max(0, item.value - item.target), item.unit),
        });
      }
      const gap = isRatio(item.unit)
        ? `${(Math.max(0, item.target - item.value) * 100).toFixed(2)}%`
        : formatRaw(Math.max(0, item.target - item.value), item.unit);
      return t('subGap', {
        pct: (item.attainment * 100).toFixed(2),
        gap,
      });
    }
    if (item.priorValue != null)
      return t('subPrior', { v: formatRaw(item.priorValue, item.unit) });
    return null;
  };

  const statusTag = (item: LedgerLibraryItem) => {
    if (item.targetStatus === 'MET' || item.targetStatus === 'UNMET') {
      const op = item.direction === 'D' ? '≤' : '≥';
      const key = item.targetStatus === 'MET' ? 'targetMet' : 'targetUnmet';
      return (
        <Tag color={TARGET_COLOR[item.targetStatus]}>
          {t(key, { op, target: formatRaw(item.target, item.unit) })}
        </Tag>
      );
    }
    return (
      <Tag color={TARGET_COLOR[item.targetStatus] ?? 'default'}>
        {t(`target.${item.targetStatus}`)}
      </Tag>
    );
  };

  const deltas = (item: LedgerLibraryItem) => {
    const d = delta({ ...item, highRisk: false, reason: null });
    return (
      <div
        style={{
          display: 'flex',
          justifyContent: 'space-between',
          gap: 12,
          fontSize: MUTED_FONT,
        }}
      >
        <span>
          {t('mom')} <span style={{ color: toneColor(d.tone) }}>{d.text}</span>
        </span>
        <span>
          {t('yoy')} <span style={{ color: toneColor('muted') }}>—</span>
        </span>
      </div>
    );
  };

  const card = (item: LedgerLibraryItem) => {
    const sub = subLine(item);
    return (
      <Card
        size="small"
        hoverable
        style={{ height: '100%', borderColor: themeToken.colorBorder }}
        styles={{ body: { padding: 16 } }}
      >
        <Typography.Text style={{ fontSize: MUTED_FONT, color: '#1677ff' }}>
          {item.category}
        </Typography.Text>
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 8,
          }}
        >
          <Typography.Text strong ellipsis style={{ flex: 1 }}>
            {item.name}
          </Typography.Text>
          {star(item)}
        </div>
        <div
          style={{
            fontSize: 20,
            fontWeight: 600,
            margin: '4px 0 8px',
            fontVariantNumeric: 'tabular-nums',
          }}
        >
          {formatWithUnit(item.value, item.unit)}
        </div>
        <div
          style={{
            minHeight: 34,
            display: 'flex',
            alignItems: 'center',
            marginBottom: 8,
          }}
        >
          <LibViz item={item} />
        </div>
        {sub ? (
          <Typography.Text
            type="secondary"
            style={{ fontSize: MUTED_FONT, display: 'block', marginBottom: 6 }}
          >
            {sub}
          </Typography.Text>
        ) : null}
        {deltas(item)}
        <div
          style={{
            borderTop: '1px solid #f0f0f0',
            paddingTop: 10,
            marginTop: 10,
          }}
        >
          {statusTag(item)}
        </div>
      </Card>
    );
  };

  const pageCount = Math.max(1, Math.ceil(items.length / PAGE_SIZE));
  const safePage = Math.min(page, pageCount);
  const pagedItems = items.slice(
    (safePage - 1) * PAGE_SIZE,
    safePage * PAGE_SIZE,
  );

  return (
    <Card
      size="small"
      title={
        <Space size={8}>
          <span>{t('title')}</span>
          <Typography.Text
            type="secondary"
            style={{ fontSize: MUTED_FONT, fontWeight: 400 }}
          >
            {t('count', { period, total: items.length, fav: favCount })}
          </Typography.Text>
        </Space>
      }
      extra={
        <Button type="link" size="small" onClick={resetFilters}>
          {t('reset')}
        </Button>
      }
    >
      <Space wrap style={{ marginBottom: 16, width: '100%' }}>
        <Input.Search
          allowClear
          placeholder={t('search')}
          style={{ width: 260 }}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          onSearch={load}
        />
        <Select
          allowClear
          placeholder={t('departmentAll')}
          style={{ width: 160 }}
          value={department || undefined}
          onChange={(v) => setDepartment(v ?? '')}
          options={LIBRARY_DEPARTMENTS.map((code) => ({
            value: code,
            label: intl.formatMessage({ id: departmentLabelKey(code) }),
          }))}
        />
        <Select
          allowClear
          placeholder={t('categoryAll')}
          style={{ width: 160 }}
          value={category || undefined}
          onChange={(v) => setCategory(v ?? '')}
          options={LIBRARY_CATEGORIES.map((c) => ({ value: c, label: c }))}
        />
        <Select
          style={{ width: 150 }}
          value={favorite}
          onChange={setFavorite}
          options={[
            { value: 'all', label: t('all') },
            { value: 'favorite', label: t('favorites') },
            { value: 'belowGoal', label: t('belowGoal') },
          ]}
        />
        <Button type="primary" onClick={load}>
          {t('apply')}
        </Button>
        <Button onClick={() => setView(view === 'card' ? 'list' : 'card')}>
          {view === 'card' ? t('toggleList') : t('toggleCard')}
        </Button>
      </Space>
      {error ? (
        <Alert
          type="error"
          showIcon
          message={error}
          style={{ marginBottom: 12 }}
        />
      ) : null}
      {items.length === 0 ? (
        <Empty description={t('empty')} />
      ) : view === 'card' ? (
        <Row gutter={[16, 16]}>
          {items.map((item) => (
            <Col xs={24} sm={12} xl={8} key={item.code}>
              {card(item)}
            </Col>
          ))}
        </Row>
      ) : (
        <div>
          <div style={{ overflowX: 'auto' }}>
            <div style={{ minWidth: LIST_MIN_WIDTH }}>
              {pagedItems.map((item, index) => {
                const d = delta({ ...item, highRisk: false, reason: null });
                const sub = subLine(item);
                return (
                  <div
                    key={item.code}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 16,
                      padding: '16px 4px',
                      borderTop: index === 0 ? 'none' : '1px solid #f0f0f0',
                    }}
                  >
                    <div style={{ width: 180, flex: 'none' }}>
                      <Typography.Text
                        style={{
                          fontSize: MUTED_FONT,
                          color: '#1677ff',
                          display: 'block',
                        }}
                      >
                        {item.category}
                      </Typography.Text>
                      <Typography.Text strong>{item.name}</Typography.Text>
                    </div>
                    <div
                      style={{
                        width: 180,
                        flex: 'none',
                        display: 'flex',
                        alignItems: 'center',
                        gap: 8,
                        fontSize: 18,
                        fontWeight: 600,
                        fontVariantNumeric: 'tabular-nums',
                      }}
                    >
                      {star(item)}
                      {formatWithUnit(item.value, item.unit)}
                    </div>
                    <div style={{ flex: 1, minWidth: 160 }}>
                      <LibViz item={item} />
                      {sub ? (
                        <Typography.Text
                          type="secondary"
                          style={{
                            fontSize: MUTED_FONT,
                            display: 'block',
                            marginTop: 6,
                          }}
                        >
                          {sub}
                        </Typography.Text>
                      ) : null}
                    </div>
                    <div
                      style={{
                        width: 160,
                        flex: 'none',
                        fontSize: MUTED_FONT,
                        display: 'flex',
                        flexDirection: 'column',
                        gap: 2,
                      }}
                    >
                      <span>
                        {t('mom')}{' '}
                        <span style={{ color: toneColor(d.tone) }}>
                          {d.text}
                        </span>
                      </span>
                      <span>
                        {t('yoy')}{' '}
                        <span style={{ color: toneColor('muted') }}>—</span>
                      </span>
                    </div>
                    <div style={{ width: 240, flex: 'none' }}>
                      {statusTag(item)}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
          <div
            style={{
              display: 'flex',
              justifyContent: 'flex-end',
              marginTop: 16,
            }}
          >
            <Pagination
              current={safePage}
              pageSize={PAGE_SIZE}
              total={items.length}
              showSizeChanger={false}
              onChange={setPage}
            />
          </div>
        </div>
      )}
      <Typography.Paragraph
        type="secondary"
        style={{ fontSize: MUTED_FONT, margin: '16px 0 0', lineHeight: 1.7 }}
      >
        {t('footnote')}
      </Typography.Paragraph>
    </Card>
  );
}

import { useIntl } from '@umijs/max';
import { Alert, Button, Checkbox, Flex, Select, Typography } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { usePeriod } from '@/context/PeriodContext';
import {
  type BusinessTable,
  confirmMonthlyRelease,
  getMonthlyRelease,
  getMonthlyReview,
  type MonthlyRelease,
  type MonthlyReview,
  type MonthlySource,
} from '@/services/insight';

function useCopy() {
  const intl = useIntl();
  return {
    t: (key: string, values?: Record<string, string | number>) =>
      intl.formatMessage({ id: `pages.datasources.monthly.${key}` }, values),
    table: (key: BusinessTable) =>
      intl.formatMessage({ id: `pages.datasources.sales.${key}` }),
  };
}

function quantityLabel(type: BusinessTable, delta = false) {
  if (type === 'picking') return delta ? 'pickingDelta' : 'pickingLines';
  if (type === 'inventory')
    return delta ? 'inventoryDelta' : 'averageInventory';
  return delta ? 'delta' : 'amount';
}

function SourceLine({ source }: { source: MonthlySource }) {
  const { t } = useCopy();
  return (
    <>
      <span>
        {t(quantityLabel(source.tableType), {
          rows: source.rowCount,
          amount: source.amount,
        })}
      </span>
      <Typography.Text type="secondary">
        {t('source', {
          batch: source.batchId,
          file: source.fileName,
          sheet: source.sheetName,
        })}
      </Typography.Text>
    </>
  );
}

function Snapshot({
  release,
  historical,
}: {
  release: MonthlyRelease;
  historical?: boolean;
}) {
  const { t, table } = useCopy();
  return (
    <Flex vertical gap={4}>
      <Typography.Text strong>
        {t(historical ? 'historical' : 'current', {
          version: release.version,
          id: release.datasetVersionId,
        })}
      </Typography.Text>
      {release.sources.map((source) => (
        <Flex key={source.id} wrap gap="middle">
          <span>
            {source.carried && t('carried')}
            {table(source.tableType)} {source.version} #{source.id}
          </span>
          <SourceLine source={source} />
        </Flex>
      ))}
      {release.missing.length > 0 && (
        <span>
          {t('missing', { tables: release.missing.map(table).join(' / ') })}
        </span>
      )}
    </Flex>
  );
}

interface Props {
  token: string;
  revision: string;
  onPublished: () => void;
}

export function MonthlyReleasePanel({ token, revision, onPublished }: Props) {
  const { t, table } = useCopy();
  const { refresh } = usePeriod();
  const [review, setReview] = useState<MonthlyReview>();
  const [period, setPeriod] = useState<string>();
  const [history, setHistory] = useState<MonthlyRelease>();
  const [selected, setSelected] = useState<MonthlySource[]>([]);
  const [reload, setReload] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const [published, setPublished] = useState<string>();
  const generation = useRef(0);
  const posting = useRef(false);
  const historyRequest = useRef(0);

  useEffect(() => {
    const request = ++generation.current;
    historyRequest.current++;
    posting.current = false;
    setBusy(false);
    setSelected([]);
    setHistory(undefined);
    setReview(undefined);
    setError(undefined);
    if (token)
      getMonthlyReview(token, period)
        .then((next) => {
          if (generation.current === request) setReview(next);
        })
        .catch(() => {
          if (generation.current === request) setError('readFailed');
        });
    return () => {
      generation.current++;
      historyRequest.current++;
    };
  }, [token, period, revision, reload]);

  const open = async (month: string, id?: number) => {
    const request = ++historyRequest.current;
    setHistory(undefined);
    if (!id) return;
    try {
      const release = await getMonthlyRelease(token, month, id);
      if (request === historyRequest.current) setHistory(release);
    } catch {
      if (request === historyRequest.current) setError('readFailed');
    }
  };

  const publish = async () => {
    if (posting.current || !review?.period || !selected.length) return;
    const request = generation.current;
    posting.current = true;
    setBusy(true);
    setError(undefined);
    setPublished(undefined);
    try {
      const result = await confirmMonthlyRelease(
        token,
        review.period,
        review.current?.datasetVersionId ?? 0,
        selected,
      );
      if (request !== generation.current) return;
      setPublished(result.version);
      setReload((value) => value + 1);
      refresh();
      onPublished();
    } catch {
      if (request === generation.current) setError('failed');
    } finally {
      if (request === generation.current) {
        posting.current = false;
        setBusy(false);
      }
    }
  };

  const missing =
    review?.tableTypes.filter(
      (type) => !selected.some((source) => source.tableType === type),
    ) ?? [];
  const previous =
    review?.history.filter((id) => id !== review.current?.datasetVersionId) ??
    [];
  return (
    <Flex vertical gap="small" style={{ marginTop: 20 }}>
      <Flex align="center" gap="middle" wrap>
        <Typography.Title level={5} style={{ margin: 0 }}>
          {t('title')}
        </Typography.Title>
        <Select
          aria-label={t('period')}
          style={{ minWidth: 135 }}
          loading={!review && !error}
          value={review?.period ?? period}
          disabled={busy || !review?.periods.length}
          options={review?.periods.map((value) => ({ value, label: value }))}
          onChange={(value) => {
            setPeriod(value);
            setPublished(undefined);
          }}
        />
        <Button disabled={busy} onClick={() => setReload((value) => value + 1)}>
          {t('reload')}
        </Button>
        {review?.period && previous.length > 0 && (
          <Select
            allowClear
            aria-label={t('history')}
            placeholder={t('history')}
            style={{ minWidth: 175 }}
            value={history?.datasetVersionId}
            options={previous.map((value) => ({ value, label: `#${value}` }))}
            onChange={(id) => review.period && void open(review.period, id)}
          />
        )}
      </Flex>
      {error && <Alert type="error" showIcon title={t(error)} />}
      {published && (
        <Alert
          type="success"
          showIcon
          title={t('done', { version: published })}
        />
      )}
      {history && <Snapshot release={history} historical />}
      {review?.current && <Snapshot release={review.current} />}
      {review && !review.candidates.length && (
        <Typography.Text type="secondary">{t('empty')}</Typography.Text>
      )}
      {review?.period && review.candidates.length > 0 && (
        <>
          {!review.current && <Typography.Text>{t('none')}</Typography.Text>}
          <Typography.Paragraph type="secondary">
            {t('explain')}
          </Typography.Paragraph>
          {review.candidates.map((source) => (
            <Flex key={source.id} align="center" gap="middle" wrap>
              <Checkbox
                disabled={busy}
                checked={selected.some((item) => item.id === source.id)}
                onChange={(event) => {
                  const others = selected.filter(
                    (item) => item.tableType !== source.tableType,
                  );
                  setSelected(
                    event.target.checked ? [...others, source] : others,
                  );
                }}
              >
                {t(source.carried ? 'carried' : 'selected')}
                {table(source.tableType)} {source.version} #{source.id}
              </Checkbox>
              <SourceLine source={source} />
              {!source.carried && (
                <Typography.Text strong>
                  {source.rowDelta !== null && source.amountDelta !== null
                    ? t(quantityLabel(source.tableType, true), {
                        rows: source.rowDelta,
                        amount: source.amountDelta,
                      })
                    : t('new')}
                </Typography.Text>
              )}
            </Flex>
          ))}
          <Flex align="center" gap="middle" wrap>
            <Typography.Text type={missing.length ? 'warning' : 'success'}>
              {missing.length
                ? t('missing', { tables: missing.map(table).join(' / ') })
                : t('complete')}
            </Typography.Text>
            <Button
              disabled={busy || !selected.length}
              onClick={() => setSelected([])}
            >
              {t('cancel')}
            </Button>
            <Button
              type="primary"
              disabled={!selected.length || !!error}
              loading={busy}
              onClick={() => void publish()}
            >
              {t('confirm')}
            </Button>
          </Flex>
        </>
      )}
    </Flex>
  );
}

import { useEffect, useLayoutEffect, useMemo, useState } from 'react';
import { getRankingOrders, type ReportItem } from '@/services/insight';
import {
  type OrderLine,
  readSalesRankings,
  sameRules,
} from '@/services/salesRanking';
import { useShell } from '@/shell/context';

interface Selection {
  ranking: number;
  group: number;
}

type Details = OrderLine[] | 'denied' | 'failed';

export function useRankingOrders(report: ReportItem) {
  const token = useShell().getToken();
  const { id, jsonBody, period } = report;
  const frozen = useMemo(
    () => readSalesRankings(jsonBody, period),
    [jsonBody, period],
  );
  const [selected, select] = useState<Selection>();
  const [details, setDetails] = useState<Details>();
  useLayoutEffect(() => {
    select(undefined);
    setDetails(undefined);
  }, [token, id, frozen]);
  const ranking = selected && frozen?.rankings[selected.ranking];
  const group = selected && ranking?.groups[selected.group];
  useEffect(() => {
    if (!token || !selected || !ranking || !group || !frozen) return;
    let active = true;
    getRankingOrders(token, id, selected.ranking + 1, selected.group + 1)
      .then((response) => {
        if (!active) return;
        if (
          response?.reportId !== id ||
          response.period !== period ||
          response.datasetVersionId !== frozen.release ||
          response.salesVersionId !== frozen.sales ||
          response.key !== group.key ||
          !sameRules([response.rule], [ranking.rule]) ||
          !Array.isArray(response.orders) ||
          response.orders.length !== group.rowCount ||
          response.orders.some(
            (line) =>
              !Number.isSafeInteger(line?.rowNo) ||
              line.rowNo <= 0 ||
              typeof line.orderNo !== 'string' ||
              !line.orderNo.trim() ||
              !Number.isFinite(line.grossGmv) ||
              !Number.isFinite(line.refundAmount),
          )
        ) {
          throw new Error('Unexpected order evidence');
        }
        setDetails(response.orders);
      })
      .catch((error) => {
        if (active)
          setDetails(
            [401, 403].includes(error?.response?.status) ? 'denied' : 'failed',
          );
      });
    return () => {
      active = false;
    };
  }, [token, id, period, selected, ranking, group, frozen]);

  const open = (next?: Selection) => {
    setDetails(undefined);
    select(next);
  };
  return { frozen, group, details, open };
}

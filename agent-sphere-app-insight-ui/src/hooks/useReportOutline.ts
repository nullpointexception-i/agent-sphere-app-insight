import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import {
  useMetricPeriod,
  usePeriod,
  useReportSelection,
} from '@/context/PeriodContext';
import type { CostDimension, CostRanking } from '@/services/costRanking';
import type {
  ExpenseDimension,
  ExpenseRanking,
} from '@/services/expenseRanking';
import {
  confirmReportOutline,
  getCostRankingDimensions,
  getExpenseRankingDimensions,
  getSalesRankingDimensions,
  type ReportOutlineRequest,
  type ReportPerspective,
} from '@/services/insight';
import type { SalesDimension, SalesRanking } from '@/services/salesRanking';
import { useShell } from '@/shell/context';

function validVersion(
  period: string,
  entry: { id?: number | null; rowCount?: number | null; asOf?: string | null },
) {
  return (
    (entry.id ?? 0) > 0 &&
    (entry.rowCount ?? 0) > 0 &&
    entry.asOf?.startsWith(`${period}-`)
  );
}

function useRankingOptions<T extends string>(
  token: string,
  period: string | undefined,
  version: number | undefined,
  loader: (token: string, period: string, version: number) => Promise<T[]>,
) {
  const [fields, setFields] = useState<T[] | null>();
  useLayoutEffect(() => {
    setFields(undefined);
    if (!period || !version || !token) return;
    let active = true;
    loader(token, period, version)
      .then((next) => {
        if (active) setFields(next);
      })
      .catch(() => {
        if (active) setFields(null);
      });
    return () => {
      active = false;
    };
  }, [token, period, version, loader]);
  return fields;
}

export function useReportOutline(
  templateId?: number,
  titles?: Record<string, string>,
) {
  const { period, items, loading, setPeriod } = usePeriod();
  const { selections } = useReportSelection();
  const validSelections = selections.filter((item) => item?.result);
  const token = useShell().getToken();
  const [draftMonth, setDraftMonth] = useState<string>();
  const selectionSeed = validSelections
    .map((item) => `${item.key}:${item.result?.id ?? ''}`)
    .join('|');
  const selectedSeed = validSelections.at(-1);
  const selectedResult = selectedSeed ? selectedSeed.result : undefined;
  useEffect(() => setDraftMonth(undefined), [period]);
  // Ambiguous months deliberately have no representative id, cutoff or row count.
  const available = (items ?? []).filter(
    (item) =>
      item &&
      (item.versions
        ? item.versions.some((entry) => validVersion(item.period, entry))
        : validVersion(item.period, {
            id: item.datasetVersionId,
            rowCount: item.rowCount,
            asOf: item.asOf,
          })),
  );
  const { version: reviewed } = useMetricPeriod();
  const [choice, chooseVersion] = useState<number>();
  useEffect(() => {
    if (selectedResult && selectedResult.period) {
      setDraftMonth(selectedResult.period);
      chooseVersion(selectedResult.datasetVersionId);
    } else if (!validSelections.length) {
      setDraftMonth(undefined);
      chooseVersion(undefined);
    }
  }, [selectionSeed]);
  const businessMonth = available.find(
    (item) => item.period === (draftMonth ?? period),
  );
  const versions = useMemo(
    () =>
      businessMonth?.versions?.filter((entry) =>
        validVersion(businessMonth.period, entry),
      ),
    [businessMonth],
  );
  const choiceId =
    choice ??
    (selectedResult && selectedResult.period === businessMonth?.period
      ? selectedResult.datasetVersionId
      : period === businessMonth?.period
        ? reviewed?.id
        : undefined);
  const selectedVersion =
    versions?.length === 1
      ? versions[0]
      : versions?.find((item) => item.id === choiceId);
  const month = useMemo(
    () =>
      selectedVersion && businessMonth
        ? {
            ...businessMonth,
            datasetVersionId: selectedVersion.id,
            asOf: selectedVersion.asOf,
            version: selectedVersion.version,
            rowCount: selectedVersion.rowCount,
          }
        : versions
          ? undefined
          : businessMonth,
    [businessMonth, selectedVersion, versions],
  );
  const [view, setView] = useState<ReportPerspective>();
  const included = validSelections.filter(
    (item) =>
      item.perspective === view?.code &&
      item.result.period === month?.period &&
      item.result.datasetVersionId === month?.datasetVersionId,
  );
  const selectionConflict = validSelections.length > 0 && included.length === 0;
  const [selected, setSelected] = useState<string[]>([]);
  const [salesRankings, setSalesRankings] = useState<SalesRanking[]>([]);
  const [costRankings, setCostRankings] = useState<CostRanking[]>([]);
  const [expenseRankings, setExpenseRankings] = useState<ExpenseRanking[]>([]);
  const salesRankingFields = useRankingOptions<SalesDimension>(
    token,
    view?.code === 'SALES' ? month?.period : undefined,
    month?.datasetVersionId ?? undefined,
    getSalesRankingDimensions,
  );
  const costRankingFields = useRankingOptions<CostDimension>(
    token,
    view && view.code !== 'SALES' ? month?.period : undefined,
    month?.datasetVersionId ?? undefined,
    getCostRankingDimensions,
  );
  const expenseRankingFields = useRankingOptions<ExpenseDimension>(
    token,
    view && view.code !== 'SALES' ? month?.period : undefined,
    month?.datasetVersionId ?? undefined,
    getExpenseRankingDimensions,
  );
  const [confirmed, setConfirmed] = useState<ReportOutlineRequest>();
  const [submitting, setSubmitting] = useState(false);
  const [failed, setFailed] = useState(false);

  // Invalidate even if the user switches back to the previous month or perspective.
  const revision = useRef(0);
  useLayoutEffect(() => {
    setConfirmed(undefined);
    setFailed(false);
    setSubmitting(false);
    return () => {
      revision.current += 1;
    };
  }, [
    view,
    selected,
    month,
    token,
    loading,
    templateId,
    titles,
    salesRankings,
    costRankings,
    expenseRankings,
  ]);

  const canConfirm =
    !loading &&
    !submitting &&
    !selectionConflict &&
    Boolean(view && month && selected.length) &&
    salesRankings.every((rule) =>
      salesRankingFields?.includes(rule.dimension),
    ) &&
    costRankings.every((rule) => costRankingFields?.includes(rule.dimension)) &&
    expenseRankings.every((rule) =>
      expenseRankingFields?.includes(rule.dimension),
    );
  const confirm = async () => {
    if (!canConfirm || !view || !month?.datasetVersionId) return;
    const submitted = ++revision.current;
    setSubmitting(true);
    setConfirmed(undefined);
    setFailed(false);
    try {
      const outline = await confirmReportOutline(token, {
        perspective: view.code,
        period: month.period,
        datasetVersionId: month.datasetVersionId,
        sections: selected,
        ...(salesRankings.length ? { salesRankings } : {}),
        ...(costRankings.length ? { costRankings } : {}),
        ...(expenseRankings.length ? { expenseRankings } : {}),
        ...(included.length
          ? { metricResultIds: included.map((item) => item.result.id) }
          : {}),
      });
      if (submitted !== revision.current) return;
      setConfirmed(outline);
      setPeriod(outline.period);
    } catch {
      if (submitted === revision.current) setFailed(true);
    } finally {
      if (submitted === revision.current) setSubmitting(false);
    }
  };

  const chooseView = (next?: ReportPerspective) => {
    setView(next);
    setSalesRankings([]);
    setCostRankings([]);
    setExpenseRankings([]);
    setSelected(next?.sections ?? []);
  };

  return {
    salesRankings,
    setSalesRankings,
    rankingFields: salesRankingFields,
    costRankings,
    setCostRankings,
    costRankingFields,
    expenseRankings,
    setExpenseRankings,
    expenseRankingFields,
    month,
    businessMonth,
    versions,
    chooseVersion,
    available,
    loading,
    setDraftMonth: (next: string) => {
      chooseVersion(undefined);
      setDraftMonth(next);
    },
    view,
    chooseView,
    selected,
    setSelected,
    included,
    selections: validSelections,
    selectionConflict,
    canConfirm,
    confirm,
    submitting,
    confirmed,
    failed,
  };
}

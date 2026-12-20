import { useEffect, useMemo, useRef, useState } from 'react';
import { useMetricPeriod, useReportSelection } from '@/context/PeriodContext';
import { sameCostRules } from '@/services/costRanking';
import { sameExpenseRules } from '@/services/expenseRanking';
import {
  COMPANY_SCOPE,
  executePackMetric,
  generateMonthlyReport,
  getMetricPerformance,
  getMetricResult,
  getReport,
  getReportHtml,
  type MonthlyReportRequest,
  type PackMetricResult,
  type PublishedVersion,
  type ReportItem,
  type ReportOutlineRequest,
  retryMonthlyReport,
} from '@/services/insight';
import { type FrozenRanking, sameRules } from '@/services/salesRanking';
import { useShell } from '@/shell/context';

const AOV = 'AOV';
const POLL_MS = 1200;
const ERROR_CODES = new Set([
  'AS_NOT_CONFIGURED',
  'AS_NOT_AUTHORIZED',
  'AS_TIMEOUT',
  'AS_UNAVAILABLE',
  'AS_EMPTY_BODY',
  'AS_INVALID_BODY',
  'AS_INVALID_CITATION',
  'CHAPTER_CANCELLED',
]);

export function chapterError(code: unknown) {
  return typeof code === 'string' && ERROR_CODES.has(code)
    ? `pages.reports.monthly.${code}`
    : 'pages.reports.createFailed';
}

function submitError(error: unknown) {
  const e = error as {
    response?: { status?: number; data?: { message?: string } };
    data?: { message?: string };
  };
  if (e?.response?.status === 403 || e?.response?.status === 401)
    return chapterError('AS_NOT_AUTHORIZED');
  if (e?.response?.status === 400) return 'pages.metrics.conflict';
  return chapterError(e?.response?.data?.message ?? e?.data?.message);
}

export interface ReportChapterSnapshot {
  status: string;
  analysis?: string | null;
  verification?: string | null;
  recommendation?: string | null;
  error?: string | null;
}

export function chaptersOf(report: ReportItem) {
  try {
    const body = JSON.parse(report.jsonBody ?? '') as {
      chapters?: ReportChapterSnapshot[];
      chapter?: ReportChapterSnapshot;
    };
    if (Array.isArray(body.chapters)) return body.chapters;
    return body.chapter ? [body.chapter] : [];
  } catch {
    return [];
  }
}

export function chapterOf(report: ReportItem) {
  return chaptersOf(report)[0];
}

export function failedChapterSections(report: ReportItem) {
  let sections: string[] = [];
  try {
    const body = JSON.parse(report.jsonBody ?? '') as {
      sections?: unknown;
    };
    sections = Array.isArray(body.sections)
      ? body.sections.filter(
          (section): section is string => typeof section === 'string',
        )
      : (report.sections ?? []);
  } catch {
    sections = report.sections ?? [];
  }
  return chaptersOf(report)
    .map((chapter, index) =>
      chapter.status === 'FAILED' ? sections[index] : undefined,
    )
    .filter((section): section is string => Boolean(section));
}

function sameValues<T>(left: T[] | undefined, right: T[] | undefined) {
  const a = left ?? [];
  const b = right ?? [];
  return a.length === b.length && a.every((value, index) => value === b[index]);
}

function validReport(
  report: ReportItem,
  request: MonthlyReportRequest,
  id?: number,
) {
  const body = JSON.parse(report.jsonBody ?? '');
  const chapters = Array.isArray(body.chapters)
    ? body.chapters
    : body.chapter
      ? [body.chapter]
      : [];
  const facts = Array.isArray(body.metrics) ? body.metrics : [];
  const factIds: number[] = facts
    .map((item: { resultId?: number }) => item.resultId)
    .filter((value: number | undefined): value is number =>
      Number.isSafeInteger(value),
    );
  const complete = chapters.every(
    (chapter: { status?: string }) =>
      chapter.status === 'VERIFIED' || chapter.status === 'MISSING_INPUT',
  );
  const failed = chapters.some(
    (chapter: { status?: string }) => chapter.status === 'FAILED',
  );
  const knownStatuses = chapters.every((chapter: { status?: string }) =>
    ['PENDING', 'PROCESSING', 'VERIFIED', 'MISSING_INPUT', 'FAILED'].includes(
      chapter.status ?? '',
    ),
  );
  const settled = chapters.every(
    (chapter: { status?: string }) =>
      chapter.status !== 'PENDING' && chapter.status !== 'PROCESSING',
  );
  const factsMatch = facts.every(
    (fact: {
      datasetVersionId?: number;
      period?: string;
      scopeType?: string;
      scopeKey?: string | null;
    }) =>
      fact.datasetVersionId === request.datasetVersionId &&
      fact.period === request.period &&
      fact.scopeType === 'ALL' &&
      fact.scopeKey == null,
  );
  if (
    !Number.isSafeInteger(report.id) ||
    report.id <= 0 ||
    (id && report.id !== id) ||
    report.period !== request.period ||
    report.scope !== request.scope ||
    body.perspective !== request.perspective ||
    !sameRules(
      body.salesRankings?.map((item: FrozenRanking) => item.rule),
      request.salesRankings,
    ) ||
    !sameCostRules(
      body.costRankings?.map((item: { rule: unknown }) => item.rule),
      request.costRankings,
    ) ||
    !sameExpenseRules(
      body.expenseRankings?.map((item: { rule: unknown }) => item.rule),
      request.expenseRankings,
    ) ||
    !sameValues(report.sections ?? undefined, request.sections) ||
    !sameValues(factIds, request.metricResultIds) ||
    !factsMatch ||
    chapters.length !== request.sections.length ||
    (request.sections.length === 1 &&
      request.sections[0] === 'ORDER_VALUE' &&
      facts[0]?.code !== AOV) ||
    !(
      (report.status === 'GENERATING' && knownStatuses) ||
      (report.status === 'DRAFT' && complete) ||
      (report.status === 'FAILED' && failed && settled)
    )
  ) {
    throw new Error('Unexpected monthly report snapshot');
  }
  return report;
}

function matchesPinnedResult(
  result: PackMetricResult | undefined,
  outline: ReportOutlineRequest,
  version: PublishedVersion,
  packCode: string,
  id: number,
) {
  return (
    result?.id === id &&
    result.metricCode === AOV &&
    result.packCode === packCode &&
    result.period === outline.period &&
    result.datasetVersionId === version.id &&
    result.asOf === version.asOf &&
    result.scopeType === 'ALL' &&
    result.scopeKey == null
  );
}

export function useOrderValue(
  outline: ReportOutlineRequest,
  version: PublishedVersion,
) {
  const shell = useShell();
  const token = shell.getToken();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const { results } = useMetricPeriod();
  const { selections } = useReportSelection();
  const pinnedId = outline.metricResultIds?.[0];
  const included = selections
    .filter((item) => item?.result)
    .find(
      (item) =>
        item.result.id === pinnedId && item.perspective === outline.perspective,
    )?.result;
  const reviewed = results?.find(
    (item) =>
      item.metricCode === AOV &&
      item.datasetVersionId === version.id &&
      item.packCode === packCode &&
      item.asOf === version.asOf &&
      item.period === outline.period,
  );
  const [fact, setFact] = useState<PackMetricResult>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  useEffect(() => {
    let active = true;
    setFact(undefined);
    setError(undefined);
    if (pinnedId) {
      const local = matchesPinnedResult(
        included,
        outline,
        version,
        packCode,
        pinnedId,
      )
        ? included
        : undefined;
      if (local) {
        setFact(local);
        setLoading(false);
        return () => {
          active = false;
        };
      }
      setLoading(true);
      getMetricResult(token, pinnedId)
        .then((result) => {
          if (!active) return;
          if (
            matchesPinnedResult(result, outline, version, packCode, pinnedId)
          ) {
            setFact(result);
          } else {
            setError('pages.metrics.conflict');
          }
        })
        .catch(() => {
          if (active) setError('pages.metrics.evidenceFailed');
        })
        .finally(() => {
          if (active) setLoading(false);
        });
      return () => {
        active = false;
      };
    }
    if (reviewed) {
      setFact(reviewed);
      setLoading(false);
      return () => {
        active = false;
      };
    }
    setLoading(true);
    getMetricPerformance(token, packCode, outline.period, version)
      .then((items) => {
        if (active) setFact(items.find((item) => item.metricCode === AOV));
      })
      .catch(() => {
        if (active) setError('pages.metrics.loadFailed');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [included, outline, pinnedId, reviewed, token, packCode, version]);
  const calculate = async () => {
    setLoading(true);
    setError(undefined);
    try {
      setFact(
        await executePackMetric(token, AOV, packCode, outline.period, version),
      );
    } catch (e) {
      setError(submitError(e));
    } finally {
      setLoading(false);
    }
  };
  return { fact, calculate, loading, error, packCode };
}

export function useCostExpense(
  outline: ReportOutlineRequest,
  version: PublishedVersion,
) {
  const shell = useShell();
  const token = shell.getToken();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const { results } = useMetricPeriod();
  const needed = useMemo(
    () => [
      ...(outline.costRankings?.length ? ['DIRECT_COST'] : []),
      ...(outline.expenseRankings?.length ? ['VARIABLE_COST'] : []),
    ],
    [outline.costRankings, outline.expenseRankings],
  );
  const [facts, setFacts] = useState<PackMetricResult[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string>();
  useEffect(() => {
    // Performance is newest-first. The snapshot always pins direct cost before variable cost.
    const select = (items: PackMetricResult[]) =>
      needed.flatMap((code) =>
        items.filter(
          (item) =>
            item.metricCode === code &&
            item.datasetVersionId === version.id &&
            item.packCode === packCode &&
            item.asOf === version.asOf &&
            item.period === outline.period &&
            item.scopeType === 'ALL' &&
            item.scopeKey == null,
        ),
      );
    const reviewed = select(results ?? []);
    setFacts(reviewed);
    setError(undefined);
    if (reviewed.length === needed.length) {
      setLoading(false);
      return;
    }
    setLoading(true);
    let active = true;
    getMetricPerformance(token, packCode, outline.period, version)
      .then((items) => {
        if (active) setFacts(select(items));
      })
      .catch(() => {
        if (active) setError('pages.metrics.loadFailed');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [token, packCode, outline.period, version, needed, results]);
  const calculate = async () => {
    setLoading(true);
    setError(undefined);
    try {
      const next: PackMetricResult[] = [];
      for (const code of needed) {
        next.push(
          await executePackMetric(
            token,
            code,
            packCode,
            outline.period,
            version,
          ),
        );
      }
      setFacts(next);
    } catch (e) {
      setError(submitError(e));
    } finally {
      setLoading(false);
    }
  };
  return { facts, needed, calculate, loading, error, packCode };
}

/**
 * Resolves the company-scope result ids for a confirmed multi-chapter outline.
 * Pinned ids win, then the metrics-page context; otherwise the confirmed month's
 * performance is loaded here so generation never requires a prior metrics-page
 * visit. A failed or empty load yields no ids and generation stays unavailable.
 */
export function useMultiChapterFacts(
  outline: ReportOutlineRequest,
  version: PublishedVersion,
) {
  const shell = useShell();
  const token = shell.getToken();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const { results } = useMetricPeriod();
  const pinned = outline.metricResultIds;
  const reviewed = useMemo(
    () =>
      (results ?? [])
        .filter(
          (item) =>
            item.period === outline.period &&
            item.datasetVersionId === outline.datasetVersionId &&
            item.scopeType === COMPANY_SCOPE &&
            item.scopeKey == null,
        )
        .map((item) => item.id),
    [results, outline.period, outline.datasetVersionId],
  );
  const key = `${outline.period}|${outline.datasetVersionId}`;
  const [fetched, setFetched] = useState<{ key: string; ids: number[] }>();
  useEffect(() => {
    if (pinned?.length || reviewed.length || !token) return;
    let active = true;
    getMetricPerformance(token, packCode, outline.period, version)
      .then((items) => {
        if (active) setFetched({ key, ids: items.map((item) => item.id) });
      })
      .catch(() => {
        if (active) setFetched({ key, ids: [] });
      });
    return () => {
      active = false;
    };
  }, [token, packCode, outline.period, version, pinned, reviewed, key]);
  const loaded = fetched?.key === key ? fetched.ids : [];
  const metricResultIds = pinned?.length
    ? pinned
    : reviewed.length
      ? reviewed
      : loaded;
  return { metricResultIds, packCode };
}

export function useMonthlyReport(onSaved: () => void) {
  const token = useShell().getToken();
  const request = useRef<MonthlyReportRequest | undefined>(undefined);
  const [report, setReport] = useState<ReportItem>();
  const [html, setHtml] = useState<string>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  const saved = useRef(onSaved);
  saved.current = onSaved;
  const submit = async (selection: Omit<MonthlyReportRequest, 'requestId'>) => {
    if (busy || report) return;
    setBusy(true);
    setError(undefined);
    try {
      request.current ??= { ...selection, requestId: crypto.randomUUID() };
      const draft = await generateMonthlyReport(token, request.current);
      setReport(validReport(draft, request.current));
    } catch (e) {
      setError(submitError(e));
    } finally {
      setBusy(false);
    }
  };
  const retry = async (sections: string[]) => {
    if (busy || !report || !request.current || sections.length === 0) return;
    setBusy(true);
    setError(undefined);
    try {
      const next = await retryMonthlyReport(token, report.id, sections);
      setReport(validReport(next, request.current, report.id));
    } catch (e) {
      setError(submitError(e));
    } finally {
      setBusy(false);
    }
  };
  useEffect(() => {
    const selection = request.current;
    if (!report || !selection) return;
    let active = true;
    let timer: ReturnType<typeof setTimeout>;
    const load = async () => {
      try {
        if (report.status === 'GENERATING') {
          const next = validReport(
            await getReport(token, report.id),
            selection,
            report.id,
          );
          if (!active) return;
          if (next.status === 'GENERATING') timer = setTimeout(load, POLL_MS);
          else setReport(next);
        } else {
          saved.current();
          if (report.status === 'FAILED') return;
          const body = await getReportHtml(token, report.id);
          if (!body?.trim()) throw new Error('Missing saved report HTML');
          if (active) setHtml(body);
        }
      } catch {
        if (active) setError('pages.reports.monthly.readFailed');
      }
    };
    void load();
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [report, token, revision]);
  const reload = async () => {
    setError(undefined);
    const selection = request.current;
    // A retry may have succeeded through the API while this editor held a failed snapshot.
    // Re-read it so the stale failure alert clears instead of requiring a page re-entry.
    if (report && selection && report.status === 'FAILED') {
      try {
        setReport(
          validReport(await getReport(token, report.id), selection, report.id),
        );
      } catch {
        setError('pages.reports.monthly.readFailed');
        return;
      }
    }
    setRevision((value) => value + 1);
  };
  return { report, html, busy, error, submit, retry, reload };
}

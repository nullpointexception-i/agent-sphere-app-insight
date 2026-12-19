import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react';
import {
  type DatasetPeriodItem,
  type DatasetPeriods,
  getDatasetPeriods,
  getDefaultDatasetVersion,
  type PackMetricResult,
  type PublishedVersion,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const PERIOD_KEY = 'insight.period';
const DATASET_VERSION_KEY = 'insight.datasetVersionId';

interface PeriodContextValue {
  period: string;
  periods: string[];
  items: DatasetPeriodItem[];
  datasetVersionId: number;
  loading: boolean;
  setPeriod: (period: string) => void;
  refresh: () => void;
}

interface MetricPeriodValue {
  versions: PublishedVersion[];
  version?: PublishedVersion;
  chooseVersion: (id: number) => void;
  results?: PackMetricResult[];
  remember: (results: PackMetricResult[]) => void;
}

export type ReportPerspectiveCode = 'ENTERPRISE' | 'SALES' | 'MANUFACTURING';

export interface ReportMetricSelection {
  key: string;
  perspective: ReportPerspectiveCode;
  result: PackMetricResult;
}

interface ReportSelectionValue {
  selections: ReportMetricSelection[];
  includeResult: (
    result: PackMetricResult,
    perspective: ReportPerspectiveCode,
  ) => void;
  removeResult: (key: string) => void;
}

const MetricPeriodContext = createContext<MetricPeriodValue | null>(null);
const PeriodContext = createContext<PeriodContextValue | null>(null);
const ReportSelectionContext = createContext<ReportSelectionValue | null>(null);

function reportSelectionKey(
  result: PackMetricResult,
  perspective: ReportPerspectiveCode,
) {
  return [
    perspective,
    result.period ?? '',
    result.metricCode,
    result.scopeType,
    result.scopeKey ?? '',
  ].join('|');
}

function fallbackPeriod() {
  if (typeof window === 'undefined') return '';
  const stored = localStorage.getItem(PERIOD_KEY);
  if (stored) return stored;
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
}

export function PeriodProvider({ children }: { children: ReactNode }) {
  const shell = useShell();
  const token = shell.getToken();
  const [data, setData] = useState<DatasetPeriods>({
    periods: [],
    latest: null,
    items: [],
  });
  const [period, setPeriodState] = useState(fallbackPeriod);
  const [defaultVersionId, setDefaultVersionId] = useState(0);
  const [loading, setLoading] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);
  const [reportSelections, setReportSelections] = useState<
    ReportMetricSelection[]
  >([]);
  const selectionToken = useRef(token);

  useEffect(() => {
    if (selectionToken.current === token) return;
    selectionToken.current = token;
    setReportSelections([]);
  }, [token]);

  useEffect(() => {
    if (!token) {
      setLoading(false);
      return;
    }
    let active = true;
    setLoading(true);
    getDatasetPeriods(token)
      .then((result) => {
        if (!active) return;
        setData(result);
        const stored = localStorage.getItem(PERIOD_KEY);
        const next =
          stored && result.periods.includes(stored)
            ? stored
            : result.latest || result.periods[0] || stored || fallbackPeriod();
        setPeriodState(next);
        if (result.periods.length === 0) {
          getDefaultDatasetVersion(token)
            .then((version) => {
              if (!active || !version) return;
              setDefaultVersionId(version.id);
              localStorage.setItem(DATASET_VERSION_KEY, String(version.id));
            })
            .catch(() => undefined);
        }
      })
      .catch(() => {
        if (active) setData({ periods: [], latest: null, items: [] });
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [token, reloadKey]);

  useEffect(() => {
    if (!period) return;
    localStorage.setItem(PERIOD_KEY, period);
    const item = data.items.find((entry) => entry.period === period);
    if (item?.datasetVersionId) {
      localStorage.setItem(DATASET_VERSION_KEY, String(item.datasetVersionId));
    }
  }, [period, data]);

  const value = useMemo<PeriodContextValue>(() => {
    const item = data.items.find((entry) => entry.period === period);
    return {
      period,
      periods: data.periods,
      items: data.items,
      datasetVersionId: item?.datasetVersionId ?? defaultVersionId,
      loading,
      setPeriod: setPeriodState,
      refresh: () => setReloadKey((key) => key + 1),
    };
  }, [period, data, loading, defaultVersionId]);

  const metricPeriod = useMetricSelection(
    value,
    token,
    String(shell.appConfig?.packCode ?? 'manufacturing'),
  );
  const includeResult = useCallback(
    (result: PackMetricResult, perspective: ReportPerspectiveCode) => {
      if (
        !Number.isSafeInteger(result.id) ||
        result.id <= 0 ||
        !result.period ||
        !Number.isSafeInteger(result.datasetVersionId) ||
        result.datasetVersionId <= 0 ||
        !result.scopeType
      ) {
        return;
      }
      const key = reportSelectionKey(result, perspective);
      setReportSelections((current) => {
        const next = current.filter((item) => item.key !== key);
        return [...next, { key, perspective, result }];
      });
    },
    [],
  );
  const removeResult = useCallback((key: string) => {
    setReportSelections((current) =>
      current.filter((item) => item.key !== key),
    );
  }, []);
  const reportSelection = useMemo<ReportSelectionValue>(
    () => ({ selections: reportSelections, includeResult, removeResult }),
    [includeResult, removeResult, reportSelections],
  );
  return (
    <PeriodContext.Provider value={value}>
      <ReportSelectionContext.Provider value={reportSelection}>
        <MetricPeriodContext.Provider value={metricPeriod}>
          {children}
        </MetricPeriodContext.Provider>
      </ReportSelectionContext.Provider>
    </PeriodContext.Provider>
  );
}

// The legacy representative version is not a valid implicit choice for a multi-version month.
function useMetricSelection(
  context: PeriodContextValue,
  token: string | null | undefined,
  packCode: string,
) {
  const { period, items, loading } = context;
  const [choice, chooseVersion] = useState<number>();
  const [selection, setSelection] = useState<{
    versionId: number;
    results: PackMetricResult[];
  }>();
  useEffect(() => {
    chooseVersion(undefined);
    setSelection(undefined);
  }, [token, period, packCode]);
  const versions = useMemo(() => {
    if (loading || !token) return [];
    const month = items.find((item) => item.period === period);
    return (month?.versions ?? []).filter((item) =>
      item.asOf?.startsWith(`${period}-`),
    );
  }, [token, period, items, loading]);
  const version =
    versions.length === 1
      ? versions[0]
      : versions.find((item) => item.id === choice);
  const versionId = version?.id;
  const remember = useCallback(
    (results: PackMetricResult[]) => {
      if (versionId) setSelection({ versionId, results });
    },
    [versionId],
  );
  return {
    versions,
    version,
    chooseVersion,
    remember,
    results:
      selection && selection.versionId === versionId
        ? selection.results
        : undefined,
  };
}

export function useMetricPeriod() {
  const value = useContext(MetricPeriodContext);
  if (!value)
    throw new Error('useMetricPeriod must be used inside PeriodProvider');
  return value;
}

export function useReportSelection() {
  const value = useContext(ReportSelectionContext);
  if (!value)
    throw new Error('useReportSelection must be used inside PeriodProvider');
  return value;
}

export function usePeriod() {
  const value = useContext(PeriodContext);
  if (!value) {
    throw new Error('usePeriod must be used inside PeriodProvider');
  }
  return value;
}

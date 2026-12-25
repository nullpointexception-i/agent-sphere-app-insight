import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useEffect,
  useMemo,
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

const MetricPeriodContext = createContext<MetricPeriodValue | null>(null);
const PeriodContext = createContext<PeriodContextValue | null>(null);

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
  return (
    <PeriodContext.Provider value={value}>
      <MetricPeriodContext.Provider value={metricPeriod}>
        {children}
      </MetricPeriodContext.Provider>
    </PeriodContext.Provider>
  );
}

// The legacy representative version is not a valid implicit choice for a multi-version month.
// Choices and remembered results are keyed by token/period/pack so a context
// switch invalidates them during render, without an effect that could wipe a
// selection made by a child page in the same commit.
function useMetricSelection(
  context: PeriodContextValue,
  token: string | null | undefined,
  packCode: string,
) {
  const { period, items, loading } = context;
  const selectionKey = `${token ?? ''}|${period}|${packCode}`;
  const [choice, setChoice] = useState<{ key: string; id: number }>();
  const [selection, setSelection] = useState<{
    key: string;
    versionId: number;
    results: PackMetricResult[];
  }>();
  const chooseVersion = useCallback(
    (id: number) => setChoice({ key: selectionKey, id }),
    [selectionKey],
  );
  const versions = useMemo(() => {
    if (loading || !token) return [];
    const month = items.find((item) => item.period === period);
    return (month?.versions ?? []).filter((item) =>
      item.asOf?.startsWith(`${period}-`),
    );
  }, [token, period, items, loading]);
  const activeChoice = choice?.key === selectionKey ? choice.id : undefined;
  const version =
    versions.length === 1
      ? versions[0]
      : versions.find((item) => item.id === activeChoice);
  const versionId = version?.id;
  const remember = useCallback(
    (results: PackMetricResult[]) => {
      if (versionId) setSelection({ key: selectionKey, versionId, results });
    },
    [versionId, selectionKey],
  );
  return {
    versions,
    version,
    chooseVersion,
    remember,
    results:
      selection &&
      selection.key === selectionKey &&
      selection.versionId === versionId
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

export function usePeriod() {
  const value = useContext(PeriodContext);
  if (!value) {
    throw new Error('usePeriod must be used inside PeriodProvider');
  }
  return value;
}

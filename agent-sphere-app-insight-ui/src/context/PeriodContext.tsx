import {
  createContext,
  type ReactNode,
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

  return (
    <PeriodContext.Provider value={value}>{children}</PeriodContext.Provider>
  );
}

export function usePeriod() {
  const value = useContext(PeriodContext);
  if (!value) {
    throw new Error('usePeriod must be used inside PeriodProvider');
  }
  return value;
}

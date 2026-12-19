import { useEffect, useRef, useState } from 'react';
import {
  downloadReportHtml,
  getReports,
  REPORT_HISTORY_LIMIT,
  type ReportHistoryQuery,
  type ReportItem,
} from '@/services/insight';

type FileRef = Pick<ReportItem, 'id' | 'period'>;

export function useReportDownload(token: string) {
  const [downloadFailure, setDownloadFailure] = useState<FileRef>();
  const request = useRef(0);
  useEffect(() => {
    setDownloadFailure(undefined);
    return () => {
      request.current++;
    };
  }, [token]);

  async function download({ id, period }: FileRef, reporter?: string) {
    if (!token) return;
    const current = ++request.current;
    setDownloadFailure(undefined);
    try {
      const file = await downloadReportHtml(token, id, reporter);
      if (current !== request.current) return;
      if (!file?.size) throw new Error('Empty report download');
      const url = URL.createObjectURL(file);
      try {
        const link = document.createElement('a');
        link.href = url;
        link.download = `report-${period}-${id}.html`;
        link.click();
        return true;
      } finally {
        URL.revokeObjectURL(url);
      }
    } catch {
      if (current === request.current) setDownloadFailure({ id, period });
    }
  }
  return { download, downloadFailure };
}

export function useReportHistory(token: string) {
  const files = useReportDownload(token);
  const [query, setQuery] = useState<ReportHistoryQuery>({});
  const [reports, setReports] = useState<ReportItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [failed, setFailed] = useState(false);
  const [hasMore, setHasMore] = useState(false);

  useEffect(() => {
    if (!token) return;
    let active = true;
    setLoading(true);
    setFailed(false);
    getReports(token, query)
      .then((rows) => {
        if (!active) return;
        if (!Array.isArray(rows)) throw new Error('Invalid report history');
        setReports((prior) => (query.beforeId ? [...prior, ...rows] : rows));
        setHasMore(rows.length === REPORT_HISTORY_LIMIT);
      })
      .catch(() => {
        if (active) setFailed(true);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [token, query]);

  function filter(change: ReportHistoryQuery) {
    setReports([]);
    setHasMore(false);
    setQuery((current) => ({ ...current, ...change, beforeId: undefined }));
  }

  return {
    ...files,
    query,
    reports,
    loading,
    failed,
    hasMore,
    filter,
    refresh: () => setQuery((current) => ({ ...current, beforeId: undefined })),
    retry: () => setQuery({ ...query }),
    more: () => setQuery({ ...query, beforeId: reports.at(-1)?.id }),
  };
}

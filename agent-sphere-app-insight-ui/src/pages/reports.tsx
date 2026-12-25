import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Drawer,
  Empty,
  List,
  Space,
  Spin,
  Tag,
  Typography,
} from 'antd';
import { useCallback, useEffect, useRef, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { ReportView } from '@/components/report/ReportView';
import { ReportConfigCard } from '@/components/reportConfig/ReportConfigCard';
import { useApiErrorText } from '@/hooks/useApiErrorText';
import {
  generateReport,
  getReport,
  listReports,
  retryReport,
} from '@/services/insight';
import type { ReportMeta } from '@/services/reportApi';
import { useShell } from '@/shell/context';

const POLL_MS = 1200;

export default function ReportsPage() {
  const shell = useShell();
  const user = shell.getUser();
  const signedIn = Boolean(shell.getToken());
  return <ReportsWorkspace key={`${user.tenantId}:${user.id}:${signedIn}`} />;
}

function ReportsWorkspace() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const apiErrorText = useApiErrorText();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const [meta, setMeta] = useState<ReportMeta | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [history, setHistory] = useState<ReportMeta[]>([]);
  const pollRef = useRef<number | null>(null);

  const stopPoll = useCallback(() => {
    if (pollRef.current !== null) {
      window.clearTimeout(pollRef.current);
      pollRef.current = null;
    }
  }, []);

  useEffect(() => stopPoll, [stopPoll]);

  const poll = useCallback(
    (id: number) => {
      stopPoll();
      const tick = async () => {
        if (!token) return;
        try {
          const next = await getReport(token, id);
          setMeta(next);
          if (next.status === 'GENERATING') {
            pollRef.current = window.setTimeout(() => void tick(), POLL_MS);
          } else {
            setBusy(false);
          }
        } catch (e) {
          setBusy(false);
          setError(apiErrorText(e));
        }
      };
      void tick();
    },
    [token, stopPoll, apiErrorText],
  );

  const generate = async (selection: {
    perspective: string;
    period: string;
    sections: string[];
  }) => {
    if (!token || busy) return;
    setBusy(true);
    setError(null);
    try {
      const created = await generateReport(token, selection);
      setMeta(created);
      poll(created.id);
    } catch (e) {
      setBusy(false);
      setError(apiErrorText(e));
    }
  };

  const retry = async () => {
    if (!token || !meta) return;
    setBusy(true);
    setError(null);
    try {
      const next = await retryReport(token, meta.id, []);
      setMeta(next);
      setBusy(false);
    } catch (e) {
      setBusy(false);
      setError(apiErrorText(e));
    }
  };

  const openHistory = async () => {
    setHistoryOpen(true);
    if (!token) return;
    try {
      setHistory(await listReports(token));
    } catch (e) {
      setError(apiErrorText(e));
    }
  };

  const openReport = async (id: number) => {
    if (!token) return;
    stopPoll();
    setBusy(false);
    try {
      setMeta(await getReport(token, id));
      setHistoryOpen(false);
    } catch (e) {
      setError(apiErrorText(e));
    }
  };

  const chapters = meta ? (JSON.parse(meta.jsonBody).chapters ?? []) : [];
  const done = chapters.filter(
    (chapter: { status: string }) =>
      chapter.status !== 'PENDING' && chapter.status !== 'PROCESSING',
  ).length;

  return (
    <PageShell
      title={intl.formatMessage({ id: 'menu.reports' })}
      description={intl.formatMessage({ id: 'pages.reports.description' })}
    >
      <div className="insight-reports-no-print">
        <ReportConfigCard
          onGenerate={(selection) => void generate(selection)}
        />
        {error ? (
          <Alert
            type="error"
            showIcon
            message={error}
            style={{ marginBottom: 16 }}
          />
        ) : null}
        {busy && meta ? (
          <Alert
            type="info"
            showIcon
            message={t('generating', { done, total: chapters.length })}
            style={{ marginBottom: 16 }}
          />
        ) : null}
        {meta && meta.status === 'FAILED' ? (
          <Alert
            type="error"
            showIcon
            message={t('failed')}
            action={
              <Button size="small" onClick={() => void retry()}>
                {t('retry')}
              </Button>
            }
            style={{ marginBottom: 16 }}
          />
        ) : null}
      </div>
      {meta && meta.status !== 'GENERATING' ? (
        <ReportView key={meta.id} meta={meta} token={token ?? ''} />
      ) : null}
      <div className="insight-reports-no-print">
        {!meta ? (
          <Space style={{ marginTop: 16 }}>
            <Button onClick={() => void openHistory()}>{t('history')}</Button>
          </Space>
        ) : (
          <Space style={{ marginTop: 16 }}>
            <Button onClick={() => void openHistory()}>{t('history')}</Button>
          </Space>
        )}
        <Drawer
          open={historyOpen}
          onClose={() => setHistoryOpen(false)}
          width={640}
          title={t('history')}
        >
          {history.length ? (
            <List
              dataSource={history}
              renderItem={(item) => (
                <List.Item
                  actions={[
                    <Button
                      key="open"
                      type="link"
                      onClick={() => void openReport(item.id)}
                    >
                      {t('open')}
                    </Button>,
                  ]}
                >
                  <List.Item.Meta
                    title={
                      <Space>
                        <Typography.Text>{item.templateName}</Typography.Text>
                        <Tag>{item.period}</Tag>
                        <Tag>{item.status}</Tag>
                      </Space>
                    }
                    description={`${item.createdAt} · ${item.createdByName}`}
                  />
                </List.Item>
              )}
            />
          ) : (
            <Empty description={t('empty')} />
          )}
        </Drawer>
        {busy && !meta ? <Spin style={{ marginTop: 24 }} /> : null}
      </div>
    </PageShell>
  );
}

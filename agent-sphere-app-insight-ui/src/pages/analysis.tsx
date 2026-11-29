import { useIntl, useParams } from '@umijs/max';
import { Alert, Card, Descriptions, Spin, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { Markdown } from '@/components/Markdown';
import { PageShell } from '@/components/PageShell';
import { type AnalysisItem, getAnalysis } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function AnalysisDetailPage() {
  const intl = useIntl();
  const params = useParams<{ id: string }>();
  const shell = useShell();
  const token = shell.getToken();
  const [item, setItem] = useState<AnalysisItem | null>(null);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    const id = Number(params.id);
    if (!token || !id) {
      return;
    }
    let active = true;
    getAnalysis(token, id)
      .then((data) => {
        if (active) setItem(data);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [params.id, token]);

  return (
    <PageShell
      title={t('menu.analysis')}
      description={t('pages.analysis.description')}
    >
      {failed ? (
        <Alert type="warning" showIcon title={t('pages.analysis.failed')} />
      ) : null}
      <Spin spinning={!item && !failed}>
        {item ? (
          <Card size="small">
            <Descriptions column={1} size="small">
              <Descriptions.Item label={t('pages.analysis.question')}>
                {item.question}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.analysis.createdAt')}>
                {item.createdAt ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.analysis.status')}>
                {item.status ?? '-'}
              </Descriptions.Item>
            </Descriptions>
            <div style={{ marginTop: 16 }}>
              {item.answer ? (
                <Markdown>{item.answer}</Markdown>
              ) : (
                <Typography.Text type="secondary">-</Typography.Text>
              )}
            </div>
            {item.toolCalls ? (
              <div style={{ marginTop: 16 }}>
                <Typography.Title level={5}>
                  {t('pages.analysis.toolCalls')}
                </Typography.Title>
                <pre style={{ whiteSpace: 'pre-wrap' }}>{item.toolCalls}</pre>
              </div>
            ) : null}
            {item.citations ? (
              <div style={{ marginTop: 16 }}>
                <Typography.Title level={5}>
                  {t('pages.analysis.citations')}
                </Typography.Title>
                <pre style={{ whiteSpace: 'pre-wrap' }}>{item.citations}</pre>
              </div>
            ) : null}
          </Card>
        ) : null}
      </Spin>
    </PageShell>
  );
}

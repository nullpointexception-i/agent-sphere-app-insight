import { useIntl, useNavigate } from '@umijs/max';
import { Alert, Button, Card, Space, Typography } from 'antd';
import { PageShell } from '@/components/PageShell';

export default function ModelConnectionPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const t = (id: string) => intl.formatMessage({ id });

  return (
    <PageShell
      title={t('pages.deepseek.title')}
      description={t('pages.deepseek.description')}
    >
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        title={t('pages.deepseek.managedByAs')}
        description={t('pages.deepseek.managedByAsHint')}
      />
      <Card size="small">
        <Space orientation="vertical" size={12}>
          <Typography.Paragraph style={{ margin: 0 }}>
            {t('pages.deepseek.policy')}
          </Typography.Paragraph>
          <Space wrap>
            <Button type="primary" onClick={() => navigate('/model')}>
              {t('menu.model')}
            </Button>
            <Button onClick={() => navigate('/settings')}>
              {t('menu.settings')}
            </Button>
          </Space>
        </Space>
      </Card>
    </PageShell>
  );
}

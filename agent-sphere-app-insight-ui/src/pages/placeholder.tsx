import { useIntl, useLocation } from '@umijs/max';
import { Alert, Card, Empty, Space, Tag } from 'antd';
import { PageShell } from '@/components/PageShell';
import { findPage } from '@/constants/pages';

export default function PlaceholderPage() {
  const intl = useIntl();
  const location = useLocation();
  const page = findPage(location.pathname);
  const t = (id: string) => intl.formatMessage({ id });

  return (
    <PageShell title={t(page.titleKey)} description={t(page.descKey)}>
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        title={t('pages.placeholder.title')}
        description={t('pages.placeholder.description')}
      />
      <Card size="small">
        <Space orientation="vertical" size={8}>
          <Tag>{t('pages.placeholder.status')}</Tag>
          <span>{t('pages.placeholder.planned')}</span>
        </Space>
        <Empty
          style={{ marginTop: 24 }}
          description={t('pages.placeholder.empty')}
        />
      </Card>
    </PageShell>
  );
}

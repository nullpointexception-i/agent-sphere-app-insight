import { useIntl, useNavigate } from '@umijs/max';
import { Alert, Button, Card, Descriptions, Input, Space } from 'antd';
import { useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { useShell } from '@/shell/context';

const SCENE_KEY = 'insight.chatSceneId';
const DATASET_VERSION_KEY = 'insight.datasetVersionId';

export default function SettingsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const user = shell.getUser();
  const [sceneId, setSceneId] = useState(localStorage.getItem(SCENE_KEY) ?? '');
  const [saved, setSaved] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const datasetVersionId = localStorage.getItem(DATASET_VERSION_KEY) ?? '-';

  const save = () => {
    localStorage.setItem(SCENE_KEY, sceneId.trim());
    setSaved(true);
  };

  return (
    <PageShell
      title={t('pages.settings.title')}
      description={t('pages.settings.description')}
    >
      <Card size="small" style={{ marginBottom: 16 }}>
        <Descriptions column={1} size="small">
          <Descriptions.Item label={t('pages.settings.tenant')}>
            #{user.tenantId}
          </Descriptions.Item>
          <Descriptions.Item label={t('pages.settings.user')}>
            {user.name}
          </Descriptions.Item>
          <Descriptions.Item label={t('pages.settings.datasetVersion')}>
            {datasetVersionId}
          </Descriptions.Item>
        </Descriptions>
        <Button size="small" onClick={() => navigate('/audit')}>
          {t('pages.settings.audit')}
        </Button>
      </Card>

      <Card size="small" title={t('pages.settings.chatTitle')}>
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.settings.chatHint')}
        />
        <Space>
          <Input
            value={sceneId}
            onChange={(event) => {
              setSceneId(event.target.value);
              setSaved(false);
            }}
            placeholder={t('pages.settings.scenePlaceholder')}
            style={{ width: 280 }}
          />
          <Button type="primary" onClick={save}>
            {t('pages.settings.save')}
          </Button>
          {saved ? (
            <span style={{ color: '#389e0d' }}>
              {t('pages.settings.saved')}
            </span>
          ) : null}
        </Space>
      </Card>
    </PageShell>
  );
}

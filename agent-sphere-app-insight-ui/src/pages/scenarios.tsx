import { useIntl, useNavigate } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  Input,
  InputNumber,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  getScenarios,
  previewScenario,
  type ScenarioItem,
  type ScenarioResult,
  saveScenario,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const DATASET_VERSION_KEY = 'insight.datasetVersionId';

const SCENARIO_PRESETS: Record<
  string,
  { price: number; volume: number; cost: number }
> = {
  JOINT: { price: 0, volume: 10, cost: 0 },
  QUOTE: { price: 5, volume: -5, cost: 0 },
  CUSTOMER: { price: 0, volume: -10, cost: 0 },
  TARGET_PATH: { price: 3, volume: 8, cost: -2 },
};

export default function ScenariosPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [name, setName] = useState('');
  const [scenarioType, setScenarioType] = useState('JOINT');
  const [price, setPrice] = useState(0);
  const [volume, setVolume] = useState(0);
  const [cost, setCost] = useState(0);
  const [result, setResult] = useState<ScenarioResult | null>(null);
  const [items, setItems] = useState<ScenarioItem[]>([]);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem(DATASET_VERSION_KEY);
  const datasetVersionId = raw ? Number(raw) : 0;

  const load = () => {
    if (!token) return;
    getScenarios(token)
      .then(setItems)
      .catch(() => setFailed(true));
  };

  useEffect(() => {
    load();
  }, [token]);

  const body = () => ({
    name: name.trim() || t('menu.scenarios'),
    datasetVersionId,
    priceChangePct: price,
    volumeChangePct: volume,
    costChangePct: cost,
    scenarioType,
  });

  const applyPreset = (value: string) => {
    setScenarioType(value);
    const preset = SCENARIO_PRESETS[value];
    if (preset) {
      setPrice(preset.price);
      setVolume(preset.volume);
      setCost(preset.cost);
    }
  };

  const preview = async () => {
    if (!token || !datasetVersionId) {
      setFailed(true);
      return;
    }
    setBusy(true);
    try {
      setResult(await previewScenario(token, body()));
      setFailed(false);
    } catch {
      setFailed(true);
    } finally {
      setBusy(false);
    }
  };

  const save = async () => {
    if (!token || !datasetVersionId) {
      setFailed(true);
      return;
    }
    setBusy(true);
    try {
      await saveScenario(token, body());
      load();
    } catch {
      setFailed(true);
    } finally {
      setBusy(false);
    }
  };

  const money = (value: number | null | undefined) =>
    value === null || value === undefined ? '-' : value.toLocaleString();

  return (
    <PageShell
      title={t('pages.scenarios.title')}
      description={t('pages.scenarios.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.scenarios.failed')}
        />
      ) : null}
      <Card
        size="small"
        title={t('pages.scenarios.assumptions')}
        style={{ marginBottom: 16 }}
      >
        <Space orientation="vertical" style={{ width: 360 }}>
          <Input
            value={name}
            onChange={(event) => setName(event.target.value)}
            placeholder={t('common.name')}
          />
          <div>
            <Typography.Text type="secondary">
              {t('pages.scenarios.type')}
            </Typography.Text>
            <Select
              value={scenarioType}
              onChange={applyPreset}
              style={{ width: '100%' }}
              options={[
                { value: 'JOINT', label: t('pages.scenarios.type.JOINT') },
                { value: 'QUOTE', label: t('pages.scenarios.type.QUOTE') },
                {
                  value: 'CUSTOMER',
                  label: t('pages.scenarios.type.CUSTOMER'),
                },
                {
                  value: 'TARGET_PATH',
                  label: t('pages.scenarios.type.TARGET_PATH'),
                },
              ]}
            />
          </div>
          <div>
            <Typography.Text type="secondary">
              {t('pages.scenarios.price')}
            </Typography.Text>
            <InputNumber
              value={price}
              min={-50}
              max={100}
              style={{ width: '100%' }}
              onChange={(value) => setPrice(value ?? 0)}
            />
          </div>
          <div>
            <Typography.Text type="secondary">
              {t('pages.scenarios.volume')}
            </Typography.Text>
            <InputNumber
              value={volume}
              min={-50}
              max={100}
              style={{ width: '100%' }}
              onChange={(value) => setVolume(value ?? 0)}
            />
          </div>
          <div>
            <Typography.Text type="secondary">
              {t('pages.scenarios.cost')}
            </Typography.Text>
            <InputNumber
              value={cost}
              min={-50}
              max={100}
              style={{ width: '100%' }}
              onChange={(value) => setCost(value ?? 0)}
            />
          </div>
          <Space>
            <Button
              type="primary"
              loading={busy}
              onClick={() => void preview()}
            >
              {t('pages.scenarios.preview')}
            </Button>
            <Button loading={busy} onClick={() => void save()}>
              {t('pages.scenarios.save')}
            </Button>
          </Space>
          <Typography.Text type="secondary">
            {t('pages.scenarios.constraint')}
          </Typography.Text>
        </Space>
      </Card>

      {result ? (
        <Card
          size="small"
          title={t('pages.scenarios.previewTitle')}
          style={{ marginBottom: 16 }}
        >
          <Descriptions size="small" column={2}>
            <Descriptions.Item label={t('pages.scenarios.baseRevenue')}>
              {money(result.baseRevenue)}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.scenarios.scenarioRevenue')}>
              {money(result.scenarioRevenue)}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.scenarios.revenueDelta')}>
              {money(result.revenueDelta)}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.scenarios.baseGrossProfit')}>
              {money(result.baseGrossProfit)}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.scenarios.scenarioGrossProfit')}>
              {money(result.scenarioGrossProfit)}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.scenarios.grossProfitDelta')}>
              {money(result.grossProfitDelta)}
            </Descriptions.Item>
            <Descriptions.Item label={t('pages.scenarios.margin')}>
              {result.scenarioMargin === null
                ? '-'
                : `${(result.scenarioMargin * 100).toFixed(2)}%`}
            </Descriptions.Item>
          </Descriptions>
          <Space size={4} wrap>
            {result.notes.map((note) => (
              <Tag key={note}>{t(`pages.scenarios.note.${note}`)}</Tag>
            ))}
          </Space>
        </Card>
      ) : null}

      <Card
        size="small"
        title={t('pages.scenarios.list')}
        extra={
          <Button size="small" onClick={() => navigate('/proposals')}>
            {t('menu.proposals')}
          </Button>
        }
      >
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={items}
          locale={{ emptyText: t('pages.scenarios.empty') }}
          columns={[
            { title: t('common.name'), dataIndex: 'name' },
            {
              title: t('pages.scenarios.type'),
              dataIndex: 'scenarioType',
              width: 140,
              render: (value: string | null) =>
                t(`pages.scenarios.type.${value ?? 'JOINT'}`),
            },
            {
              title: t('pages.scenarios.price'),
              dataIndex: ['assumptions', 'priceChangePct'],
            },
            {
              title: t('pages.scenarios.volume'),
              dataIndex: ['assumptions', 'volumeChangePct'],
            },
            {
              title: t('pages.scenarios.cost'),
              dataIndex: ['assumptions', 'costChangePct'],
            },
            {
              title: t('pages.scenarios.scenarioRevenue'),
              dataIndex: ['result', 'scenarioRevenue'],
              render: (value: number) => money(value),
            },
            {
              title: t('pages.scenarios.grossProfitDelta'),
              dataIndex: ['result', 'grossProfitDelta'],
              render: (value: number) => money(value),
            },
            {
              title: t('common.createdAt'),
              dataIndex: 'createdAt',
              width: 180,
            },
          ]}
        />
      </Card>
    </PageShell>
  );
}

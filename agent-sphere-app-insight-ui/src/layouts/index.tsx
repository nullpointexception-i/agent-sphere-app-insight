import {
  ApartmentOutlined,
  BarChartOutlined,
  BookOutlined,
  BulbOutlined,
  CheckSquareOutlined,
  CloudUploadOutlined,
  ExperimentOutlined,
  FileTextOutlined,
  HistoryOutlined,
  MessageOutlined,
  SearchOutlined,
  SettingOutlined,
  WarningOutlined,
} from '@ant-design/icons';
import { getIntl, Outlet, useLocation, useNavigate } from '@umijs/max';
import {
  Badge,
  Button,
  Drawer,
  Dropdown,
  Layout,
  List,
  Menu,
  Select,
  Typography,
} from 'antd';
import type { ReactNode } from 'react';
import { useEffect, useMemo, useState } from 'react';
import { findPage, PAGES } from '@/constants/pages';
import { type AnalysisItem, getAnalyses } from '@/services/insight';
import { useShell } from '@/shell/context';

const SIDER_WIDTH = 208;
const PERIOD_KEY = 'insight.period';

function periodOptions() {
  const now = new Date();
  return Array.from({ length: 12 }, (_, index) => {
    const date = new Date(now.getFullYear(), now.getMonth() - index, 1);
    const value = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
    return { value, label: value };
  });
}

const ICONS: Record<string, ReactNode> = {
  ask: <MessageOutlined />,
  metrics: <BarChartOutlined />,
  reports: <FileTextOutlined />,
  knowledge: <BookOutlined />,
  trusted: <SearchOutlined />,
  findings: <WarningOutlined />,
  scenarios: <ExperimentOutlined />,
  skills: <BulbOutlined />,
  readiness: <CheckSquareOutlined />,
  datasources: <CloudUploadOutlined />,
  model: <ApartmentOutlined />,
  actions: <CheckSquareOutlined />,
};

export default function InsightLayout() {
  const intl = getIntl();
  const navigate = useNavigate();
  const location = useLocation();
  const shell = useShell();
  const user = shell.getUser();
  const [historyOpen, setHistoryOpen] = useState(false);
  const [analyses, setAnalyses] = useState<AnalysisItem[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [period, setPeriod] = useState(
    () => localStorage.getItem(PERIOD_KEY) ?? periodOptions()[0].value,
  );
  const current = findPage(location.pathname);
  const t = (id: string) => intl.formatMessage({ id });

  const menuItems = useMemo(() => {
    const toItem = (page: (typeof PAGES)[number]) => ({
      key: page.key,
      icon: ICONS[page.key],
      label: t(page.titleKey),
    });
    const main = PAGES.filter((page) => page.group === 'main').map(toItem);
    const more = PAGES.filter((page) => page.group === 'more').map(toItem);
    return [
      ...main,
      {
        key: 'more',
        icon: <SettingOutlined />,
        label: t('menu.more'),
        children: more,
      },
    ];
  }, [intl]);

  const go = (key: string) => {
    const page = PAGES.find((item) => item.key === key);
    if (page) {
      navigate(page.path);
    }
  };

  const changePeriod = (value: string) => {
    setPeriod(value);
    localStorage.setItem(PERIOD_KEY, value);
  };

  const accountItems = [
    {
      key: 'account',
      label: t('menu.account'),
      onClick: () => navigate('/settings'),
    },
    {
      key: 'department',
      label: t('menu.department'),
      onClick: () => navigate('/department'),
    },
    {
      key: 'audit',
      label: t('pages.settings.audit'),
      onClick: () => navigate('/audit'),
    },
  ];

  const token = shell.getToken();
  useEffect(() => {
    if (!historyOpen || !token) {
      return;
    }
    let active = true;
    setHistoryLoading(true);
    getAnalyses(token)
      .then((items) => {
        if (active) setAnalyses(items);
      })
      .catch(() => {
        if (active) setAnalyses([]);
      })
      .finally(() => {
        if (active) setHistoryLoading(false);
      });
    return () => {
      active = false;
    };
  }, [historyOpen, token]);

  return (
    <Layout
      style={{
        height: 'calc(100vh - 200px)',
        minHeight: 480,
        overflow: 'hidden',
        background: '#f5f7fa',
      }}
    >
      <Layout.Sider
        width={SIDER_WIDTH}
        theme="light"
        style={{
          height: '100%',
          overflow: 'hidden',
          borderRight: '1px solid #f0f0f0',
        }}
      >
        <div
          style={{
            height: '100%',
            display: 'flex',
            flexDirection: 'column',
            overflow: 'hidden',
          }}
        >
          <div style={{ padding: '18px 16px 10px', flex: '0 0 auto' }}>
            <Typography.Text strong>{t('menu.brand')}</Typography.Text>
            <div>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {t('menu.brandSub')}
              </Typography.Text>
            </div>
          </div>
          <div style={{ flex: '1 1 auto', minHeight: 0, overflowY: 'auto' }}>
            <Menu
              mode="inline"
              selectedKeys={[current.key]}
              defaultOpenKeys={['more']}
              items={menuItems}
              style={{ borderInlineEnd: 0 }}
              onClick={({ key }) => go(key)}
            />
          </div>
        </div>
      </Layout.Sider>

      <Layout style={{ height: '100%', overflow: 'hidden' }}>
        <Layout.Header
          style={{
            flex: '0 0 56px',
            background: '#fff',
            borderBottom: '1px solid #f0f0f0',
            padding: '0 20px',
            height: 56,
            lineHeight: '56px',
            display: 'flex',
            alignItems: 'center',
            gap: 12,
          }}
        >
          <Typography.Text type="secondary">{t('menu.brand')}</Typography.Text>
          <Typography.Text type="secondary">/</Typography.Text>
          <Typography.Text strong>{t(current.titleKey)}</Typography.Text>
          <span style={{ flex: 1 }} />
          <Badge count={0} showZero={false}>
            <Button size="small" onClick={() => navigate('/actions')}>
              {t('menu.actions')}
            </Button>
          </Badge>
          <Select
            size="small"
            value={period}
            options={periodOptions()}
            onChange={changePeriod}
            style={{ width: 110 }}
          />
          <Button
            size="small"
            icon={<HistoryOutlined />}
            onClick={() => setHistoryOpen(true)}
          >
            {t('menu.history')}
          </Button>
          <Dropdown menu={{ items: accountItems }}>
            <Button size="small">{user.name || user.tenantId}</Button>
          </Dropdown>
        </Layout.Header>

        <Layout.Content
          style={{
            flex: '1 1 auto',
            minHeight: 0,
            overflow: 'auto',
            padding: 0,
          }}
        >
          <Outlet />
        </Layout.Content>

        <div
          style={{
            flex: '0 0 auto',
            margin: '0 24px 12px',
            padding: '8px 14px',
            background: '#fff',
            border: '1px solid #f0f0f0',
            borderRadius: 8,
            maxHeight: 64,
            overflowY: 'auto',
          }}
        >
          <Typography.Text strong>{t('guide.title')}</Typography.Text>
          <div>
            <Typography.Text type="secondary">
              {t(current.guideKey)}
            </Typography.Text>
          </div>
        </div>
      </Layout>

      <Drawer
        title={t('menu.history')}
        open={historyOpen}
        onClose={() => setHistoryOpen(false)}
        size={420}
      >
        <List
          loading={historyLoading}
          dataSource={analyses}
          locale={{ emptyText: t('pages.history.empty') }}
          renderItem={(item) => (
            <List.Item
              style={{ cursor: 'pointer' }}
              onClick={() => {
                setHistoryOpen(false);
                navigate(`/analysis/${item.id}`);
              }}
            >
              <List.Item.Meta
                title={item.question}
                description={`${item.createdAt ?? ''} · ${item.status ?? ''}`}
              />
            </List.Item>
          )}
        />
      </Drawer>
    </Layout>
  );
}

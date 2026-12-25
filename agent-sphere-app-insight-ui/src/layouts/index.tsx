import {
  ApartmentOutlined,
  ApiOutlined,
  BarChartOutlined,
  BookOutlined,
  BulbOutlined,
  CheckSquareOutlined,
  CloudUploadOutlined,
  CompassOutlined,
  ExperimentOutlined,
  FileTextOutlined,
  FundProjectionScreenOutlined,
  HistoryOutlined,
  HomeOutlined,
  MessageOutlined,
  PlusOutlined,
  SearchOutlined,
  SettingOutlined,
  UnorderedListOutlined,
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
import { useEffect, useMemo, useRef, useState } from 'react';
import {
  CHAT_SCENE_STORAGE_KEY,
  INSIGHT_APP_KEY,
  sceneTrainingRoute,
} from '@/constants/chat';
import { findPage, PAGES, REPORT_HISTORY_ID } from '@/constants/pages';
import { PeriodProvider, usePeriod } from '@/context/PeriodContext';
import {
  type AnalysisItem,
  getActions,
  getAnalyses,
  getPackManifest,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const SIDER_WIDTH = 208;
const CHAT_PATH = '/ask';
const ACTION_CLOSED = 'CLOSED';

const ICONS: Record<string, ReactNode> = {
  home: <HomeOutlined />,
  profit: <FundProjectionScreenOutlined />,
  worklist: <UnorderedListOutlined />,
  opportunities: <CompassOutlined />,
  deepseek: <ApiOutlined />,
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

function InsightLayoutInner() {
  const intl = getIntl();
  const navigate = useNavigate();
  const location = useLocation();
  const shell = useShell();
  const user = shell.getUser();
  const { period, periods, setPeriod } = usePeriod();
  const [historyOpen, setHistoryOpen] = useState(false);
  const [analyses, setAnalyses] = useState<AnalysisItem[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [openKeys, setOpenKeys] = useState<string[]>([]);
  const [actionCount, setActionCount] = useState(0);
  const [packName, setPackName] = useState('');
  const current = findPage(location.pathname);
  const content = useRef<HTMLDivElement>(null);
  const reportsPage = current.key === 'reports';
  const t = (id: string) => intl.formatMessage({ id });
  const appName = shell.appName?.trim() || t('menu.brand');
  const token = shell.getToken();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const sceneId = String(
    shell.appConfig?.sceneId ??
      localStorage.getItem(CHAT_SCENE_STORAGE_KEY) ??
      '',
  ).trim();
  const basenameMatch = shell.basename?.match(/^\/apps\/([^/]+)/);
  const appKey = basenameMatch?.[1] || INSIGHT_APP_KEY;
  const canTrainScene =
    current.path === CHAT_PATH &&
    /^\/apps\/[^/]+/.test(shell.basename || '') &&
    /^[0-9]+$/.test(sceneId) &&
    Number(sceneId) > 0;
  const years = useMemo(
    () => Array.from(new Set(periods.map((item) => item.slice(0, 4)))).sort(),
    [periods],
  );
  const currentYear = period ? period.slice(0, 4) : years[0] || '';
  const months = useMemo(
    () =>
      periods
        .filter((item) => item.startsWith(currentYear))
        .map((item) => item.slice(5))
        .sort(),
    [periods, currentYear],
  );

  useEffect(() => {
    if (current.group === 'more') {
      setOpenKeys((keys) => (keys.includes('more') ? keys : ['more']));
    } else {
      setOpenKeys((keys) => keys.filter((key) => key !== 'more'));
    }
  }, [current.key, current.group]);

  useEffect(() => {
    if (!token) return;
    getActions(token)
      .then((items) =>
        setActionCount(
          items.filter((item) => item.status !== ACTION_CLOSED).length,
        ),
      )
      .catch(() => setActionCount(0));
  }, [token]);

  useEffect(() => {
    if (!token) return;
    getPackManifest(token, packCode)
      .then((manifest) => setPackName(manifest.name))
      .catch(() => setPackName(''));
  }, [token, packCode]);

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

  const changeYear = (year: string) => {
    const options = periods.filter((item) => item.startsWith(year));
    if (!options.length) return;
    setPeriod(options.includes(period) ? period : options[0]);
  };

  const changeMonth = (month: string) => {
    if (currentYear) setPeriod(`${currentYear}-${month}`);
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
            <button
              type="button"
              onClick={() => navigate(CHAT_PATH)}
              style={{
                background: 'none',
                border: 0,
                padding: 0,
                textAlign: 'left',
                cursor: 'pointer',
                width: '100%',
              }}
            >
              <Typography.Text
                strong
                style={{ display: 'block', fontSize: 16 }}
              >
                {appName}
              </Typography.Text>
              <Typography.Text
                type="secondary"
                style={{ display: 'block', fontSize: 10, letterSpacing: 1 }}
              >
                {t('menu.brandSubtitle')}
              </Typography.Text>
              <Typography.Text
                type="secondary"
                style={{ display: 'block', fontSize: 11, marginTop: 8 }}
              >
                {packName
                  ? `${packName} · ${t('menu.workspaceLabel')}`
                  : t('menu.workspaceLabel')}
              </Typography.Text>
            </button>
          </div>
          <div style={{ flex: '1 1 auto', minHeight: 0, overflowY: 'auto' }}>
            <Menu
              mode="inline"
              selectedKeys={[current.key]}
              openKeys={openKeys}
              onOpenChange={(keys) => setOpenKeys(keys)}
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
            flex: '0 0 auto',
            background: '#fff',
            borderBottom: '1px solid #f0f0f0',
            padding: '8px 20px',
            minHeight: 56,
            height: 'auto',
            lineHeight: '22px',
            display: 'flex',
            alignItems: 'center',
            flexWrap: 'wrap',
            gap: 12,
            rowGap: 8,
          }}
        >
          <Typography.Text type="secondary" style={{ whiteSpace: 'nowrap' }}>
            {appName}
          </Typography.Text>
          <Typography.Text type="secondary">/</Typography.Text>
          <Typography.Text strong style={{ whiteSpace: 'nowrap' }}>
            {t(current.titleKey)}
          </Typography.Text>
          <span style={{ flex: 1 }} />
          {current.path === CHAT_PATH ? (
            <>
              <Button
                size="small"
                icon={<PlusOutlined />}
                onClick={() => navigate(`${CHAT_PATH}?new=${Date.now()}`)}
              >
                {t('pages.chat.newChat')}
              </Button>
              <Button
                size="small"
                icon={<UnorderedListOutlined />}
                onClick={() => navigate(`${CHAT_PATH}?sessions=${Date.now()}`)}
              >
                {t('pages.chat.sessions.open')}
              </Button>
              {canTrainScene ? (
                <Button
                  size="small"
                  icon={<ExperimentOutlined />}
                  onClick={() =>
                    shell.navigate(sceneTrainingRoute(appKey, sceneId))
                  }
                >
                  {t('pages.chat.training')}
                </Button>
              ) : null}
            </>
          ) : null}
          <Badge count={actionCount} showZero={false}>
            <Button size="small" onClick={() => navigate('/worklist')}>
              {t('menu.actions')}
            </Button>
          </Badge>
          {years.length ? (
            <>
              <Select
                size="small"
                value={currentYear}
                options={years.map((year) => ({
                  value: year,
                  label: `${year} 年`,
                }))}
                onChange={changeYear}
                style={{ width: 96 }}
              />
              <Select
                size="small"
                value={period ? period.slice(5) : undefined}
                options={months.map((month) => ({
                  value: month,
                  label: `${Number(month)} 月`,
                }))}
                onChange={changeMonth}
                style={{ width: 86 }}
              />
            </>
          ) : (
            <Typography.Text type="secondary">{period || '-'}</Typography.Text>
          )}
          <Button
            size="small"
            icon={<HistoryOutlined />}
            onClick={() => {
              if (!reportsPage) return setHistoryOpen(true);
              const history = content.current?.querySelector<HTMLElement>(
                `#${REPORT_HISTORY_ID}`,
              );
              history?.focus();
              history?.scrollIntoView({ block: 'start' });
            }}
          >
            {t(reportsPage ? 'pages.reports.history.title' : 'menu.history')}
          </Button>
          <Dropdown menu={{ items: accountItems }}>
            <Button size="small">{user.name || user.tenantId}</Button>
          </Dropdown>
        </Layout.Header>

        <Layout.Content
          ref={content}
          style={{
            flex: '1 1 auto',
            minHeight: 0,
            overflow: 'auto',
            padding: 0,
          }}
        >
          <Outlet />
        </Layout.Content>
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

export default function InsightLayout() {
  return (
    <PeriodProvider>
      <InsightLayoutInner />
    </PeriodProvider>
  );
}

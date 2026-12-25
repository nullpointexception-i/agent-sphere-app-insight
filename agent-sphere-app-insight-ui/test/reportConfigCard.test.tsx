/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    formatMessage: ({ id }, values = {}) => {
      const messages = require('@/locales/zh-CN').default;
      return (messages[id] ?? id).replace(
        /\{(\w+)\}/g,
        (_, key) => values[key],
      );
    },
  }),
}));

jest.mock('@/shell/context', () => ({
  useShell: () => ({ getToken: () => 'test-token' }),
}));

jest.mock('@/services/insight', () => ({
  getReportCatalog: jest.fn(),
  getLedgerReview: jest.fn(),
}));

import { fireEvent, render, screen, within } from '@testing-library/react';
import { App } from 'antd';
import dayjs from 'dayjs';
import { ReportConfigCard } from '@/components/reportConfig/ReportConfigCard';
import { getLedgerReview, getReportCatalog } from '@/services/insight';

const chapter = (code: string, title: string, componentKey: string) => ({
  code,
  title,
  shortTitle: title,
  description: '',
  componentKey,
  metricCodes: [],
  params: {},
});

const CATALOG = {
  perspectives: [
    {
      code: 'dept_D00',
      name: '企业综合',
      scope: 'ALL',
      enabled: true,
      chapters: [
        chapter('01', '经营总览', 'dept-1'),
        chapter('02', '利润与收入', 'dept-2'),
        chapter('03', '年度收入与部门目标', 'dept-3'),
        chapter('04', '问题证据与跨部门协同', 'dept-4'),
        chapter('05', '资金前瞻与经营措施', 'dept-5'),
        chapter('06', '上月改善事项与本月效果', 'dept-6'),
      ],
    },
    {
      code: 'dept_D01',
      name: '销售部',
      scope: 'DEPT',
      enabled: false,
      chapters: [chapter('01', '总体情况回顾', 'sales-overview')],
    },
    {
      code: 'dept_D02',
      name: '市场电商部',
      scope: 'DEPT',
      enabled: true,
      chapters: [
        chapter('01', '经营总览', 'dept-1'),
        chapter('02', '产品相关营销投入', 'dept-2'),
        chapter('03', '目标偏差与考核依据', 'dept-3'),
        chapter('04', '问题证据与跨部门协同', 'dept-4'),
        chapter('05', '本月措施与待决事项', 'dept-5'),
        chapter('06', '上月改善事项与本月效果', 'dept-6'),
      ],
    },
    {
      code: 'dept_D09',
      name: '仓储物流部',
      scope: 'DEPT',
      enabled: true,
      chapters: [
        chapter('01', '经营总览', 'dept-1'),
        chapter('02', '月末库存结构', 'dept-2'),
        chapter('03', '目标偏差与考核依据', 'dept-3'),
        chapter('04', '问题证据与跨部门协同', 'dept-4'),
        chapter('05', '本月措施与待决事项', 'dept-5'),
        chapter('06', '上月改善事项与本月效果', 'dept-6'),
      ],
    },
    {
      code: 'sector_sales',
      name: '业务 · 销售',
      scope: 'SECTOR',
      enabled: false,
      chapters: [
        chapter('revenue', '确认净收入', 'revenue'),
        chapter('contribution', '订单贡献', 'contribution'),
        chapter('cash', '当月实际回款', 'cash'),
        chapter('overdue', '月末逾期应收', 'overdue'),
        chapter('review', '跨月复盘', 'review'),
      ],
    },
  ],
};

const sample = '新增逾期应收，按客户列出前五名。把确认净收入改名为销售净收入。';
const CURRENT_PERIOD = dayjs().format('YYYY-MM');

beforeAll(() => {
  // jsdom lacks MessageChannel; React scheduler falls back to it via ports.
  window.MessageChannel = class {
    port1 = { onmessage: undefined };
    port2 = {
      postMessage: () => setTimeout(() => this.port1.onmessage?.(), 0),
    };
  };
  window.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
  window.matchMedia = () => ({
    matches: false,
    addListener() {},
    removeListener() {},
    addEventListener() {},
    removeEventListener() {},
  });
});

beforeEach(() => {
  (getReportCatalog as jest.Mock).mockResolvedValue(CATALOG);
  (getLedgerReview as jest.Mock).mockResolvedValue({
    period: CURRENT_PERIOD,
    periods: [...new Set([CURRENT_PERIOD, '2026-10', '2026-09'])],
    candidates: [],
    current: null,
    history: [],
  });
});

function renderCard() {
  return render(
    <App>
      <ReportConfigCard />
    </App>,
  );
}

const checklist = () =>
  within(screen.getByRole('region', { name: '报告内容（可多选）' }));

test('loads backend catalog and defaults to enterprise with six chapters', async () => {
  renderCard();
  expect(await screen.findByText('已选 6 / 6 项')).toBeTruthy();
  expect(
    (screen.getByLabelText('报告年月') as HTMLInputElement).value,
  ).toBe(CURRENT_PERIOD);
  expect(checklist().getAllByRole('checkbox')).toHaveLength(6);
  expect((screen.getByRole('button', { name: '确定' }) as HTMLButtonElement).disabled).toBe(false);

  fireEvent.click(screen.getByRole('radio', { name: '按部门' }));
  expect(await screen.findByText('已选 6 / 6 项')).toBeTruthy();
  expect(screen.getByRole('checkbox', { name: /产品相关营销投入/ })).toBeTruthy();

  fireEvent.mouseDown(screen.getByRole('combobox', { name: '部门' }));
  fireEvent.click(await screen.findByTitle('仓储物流部'));
  expect(await screen.findByText('已选 6 / 6 项')).toBeTruthy();
  expect(screen.getByRole('checkbox', { name: /月末库存结构/ })).toBeTruthy();

  fireEvent.click(screen.getByRole('radio', { name: '企业综合' }));
  expect(await screen.findByText('已选 6 / 6 项')).toBeTruthy();
  expect(screen.queryByRole('combobox', { name: '部门' })).toBeNull();
});

test('unimplemented perspectives stay listed but cannot generate', async () => {
  renderCard();
  await screen.findByText('已选 6 / 6 项');
  fireEvent.click(screen.getByRole('radio', { name: '按业务' }));
  expect(await screen.findByText('已选 5 / 5 项')).toBeTruthy();
  expect((screen.getByRole('button', { name: '确定' }) as HTMLButtonElement).disabled).toBe(true);
});

test('clear disables generation and select all restores the checklist', async () => {
  renderCard();
  await screen.findByText('已选 6 / 6 项');
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  expect(screen.getByText('已选 0 / 6 项')).toBeTruthy();
  expect((screen.getByRole('button', { name: '确定' }) as HTMLButtonElement).disabled).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: '全选' }));
  expect(screen.getByText('已选 6 / 6 项')).toBeTruthy();
  expect((screen.getByRole('button', { name: '确定' }) as HTMLButtonElement).disabled).toBe(false);
});

test('one-sentence preview applies only after confirmation', async () => {
  renderCard();
  await screen.findByText('已选 6 / 6 项');
  fireEvent.click(screen.getByRole('radio', { name: '按业务' }));
  await screen.findByText('已选 5 / 5 项');
  const input = screen.getByPlaceholderText(/例如：新增逾期应收/);
  fireEvent.change(input, { target: { value: sample } });
  fireEvent.click(screen.getByRole('button', { name: '预览变更' }));
  expect(await screen.findByText('预览变更（尚未应用）')).toBeTruthy();
  expect(screen.getByText('「月末逾期应收」已在清单中，无需新增')).toBeTruthy();
  expect(screen.getByText('「月末逾期应收」图表按客户取前 5 名')).toBeTruthy();
  expect(screen.getByText('「确认净收入」改名为「销售净收入」')).toBeTruthy();

  fireEvent.click(screen.getByRole('button', { name: '取消' }));
  expect(screen.queryByText('预览变更（尚未应用）')).toBeNull();
  expect(screen.getByRole('checkbox', { name: /确认净收入/ })).toBeTruthy();
  expect(screen.queryByRole('checkbox', { name: /销售净收入/ })).toBeNull();

  fireEvent.click(screen.getByRole('button', { name: '预览变更' }));
  fireEvent.click(await screen.findByRole('button', { name: '应用变更' }));
  expect(await screen.findByRole('checkbox', { name: /销售净收入/ })).toBeTruthy();
  expect(screen.getByText('Top 5')).toBeTruthy();
  expect((input as HTMLTextAreaElement).value).toBe('');
});

test('unmatched sentences show the built-in rule hint without touching the list', async () => {
  renderCard();
  await screen.findByText('已选 6 / 6 项');
  fireEvent.change(screen.getByPlaceholderText(/例如：新增逾期应收/), {
    target: { value: '帮我看看现金流' },
  });
  fireEvent.click(screen.getByRole('button', { name: '预览变更' }));
  expect(await screen.findByText(/未识别到内置规则/)).toBeTruthy();
  expect(screen.getByText('已选 6 / 6 项')).toBeTruthy();
});

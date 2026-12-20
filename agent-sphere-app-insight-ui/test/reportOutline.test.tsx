/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  request: jest.fn(),
  useModel: () => ({ getToken: () => 'analyst' }),
  useNavigate: () => jest.fn(),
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

import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { useEffect } from 'react';
import { useReportSelection } from '@/context/PeriodContext';
import { request } from '@umijs/max';
import { PeriodProvider, usePeriod } from '@/context/PeriodContext';
import ReportsPage from '@/pages/reports';

// The full report page now includes history and comparison controls alongside the outline.
// Allow shared runners to render the page and portals without changing any application deadlines.
jest.setTimeout(30000);

const catalog = [
  {
    code: 'ENTERPRISE',
    sections: [
      'OPERATIONS_OVERVIEW',
      'PROFIT_BREAKDOWN',
      'BUDGET_ATTAINMENT',
      'ORDERS_AND_USERS',
      'INVENTORY_AND_FULFILLMENT',
      'KEY_CHANGES',
    ],
  },
  {
    code: 'SALES',
    sections: [
      'REVENUE_AND_BUDGET',
      'ORDER_VALUE',
      'REFUNDS_AND_REPURCHASE',
      'PRODUCT_CONTRIBUTION',
      'SALES_REVIEW',
    ],
  },
  {
    code: 'MANUFACTURING',
    sections: [
      'COST_OVERVIEW',
      'COST_COMPONENTS',
      'COST_AND_MARGIN',
      'INVENTORY_AND_PICKING',
      'EXCEPTION_REVIEW',
    ],
  },
];
const months = [
  { period: '2026-11', asOf: '2026-11-30', datasetVersionId: 31, rowCount: 2 },
  { period: '2026-10', asOf: '2026-10-31', datasetVersionId: 24, rowCount: 12 },
];

function TopMonth() {
  const { period } = usePeriod();
  return <output aria-label="业务月">{period}</output>;
}

beforeAll(() => {
  // jsdom lacks MessageChannel. Node's worker ports would keep Jest open.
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
  const compute = window.getComputedStyle;
  window.getComputedStyle = (element) => compute(element);
});

async function openReports({
  items = months,
  confirm,
  templates = [],
  manifest = { reportChapters: [] },
  seed = false,
  templatePreview = {
    templateId: 7,
    templateKey: 'sales-template',
    currentVersion: 1,
    proposedVersion: 2,
    currentName: '销售复盘',
    proposedName: '销售复盘',
    addedSections: [],
    removedSections: [],
    orderChanged: true,
    changedTitles: {},
    changedDisplayParams: {},
  },
} = {}) {
  localStorage.clear();
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) {
      return {
        data: {
          items,
          periods: items.map((item) => item.period),
          latest: items[0]?.period,
        },
      };
    }
    if (url.endsWith('/reports/perspectives')) return { data: catalog };
    if (url.endsWith('/reports/outline/confirm')) return confirm(options.data);
    if (url.includes('/report-templates/') && url.endsWith('/preview-update')) {
      return { data: templatePreview };
    }
    if (url.includes('/report-templates/') && url.endsWith('/versions')) {
      return { data: templates };
    }
    if (url.endsWith('/pages/reports/state'))
      return { data: { available: true } };
    if (url.endsWith('/report-templates')) return { data: templates };
    if (url.includes('/packs/')) return { data: await manifest };
    return { data: [] };
  });
  render(
    <PeriodProvider>
      {seed ? <SeedIncludedResult /> : null}
      <TopMonth />
      <ReportsPage />
    </PeriodProvider>,
  );
  await screen.findByRole('radio', { name: '企业综合' });
}

const sampleInstruction = '增加销售收入前五的商品，把订单价值改名为客单表现';
const productTopFive = { metricCode: 'SALES_REVENUE', dimension: 'product_code', limit: 5 };
const orderDraft = { sections: ['ORDER_VALUE'], sectionTitles: {}, salesRankings: [] };
const suggestedDraft = {
  sections: ['ORDER_VALUE'], sectionTitles: { ORDER_VALUE: '客单表现' }, salesRankings: [productTopFive],
};

function previewResponse({ current, instruction, ...context }, after = suggestedDraft) {
  return { data: { ...context, before: current, after } };
}

// Flush the selected perspective's ranking options before editing the outline.
async function choosePerspective(name: string) {
  const radio = screen.getByRole('radio', { name });
  await act(async () => { fireEvent.click(radio); });
}

async function startPreview(instruction = sampleInstruction) {
  fireEvent.change(screen.getByRole('textbox', { name: '大纲调整要求' }), { target: { value: instruction } });
  fireEvent.click(screen.getByRole('button', { name: '预览调整' }));
}

test('outline assistant previews a rename and a top five, cancels, then updates only the current manual draft', async () => {
  const template = { id: 7, name: '订单月报', version: 2, perspective: 'SALES', scope: 'ALL',
    status: 'PUBLISHED', sections: ['ORDER_VALUE'], sectionTitles: {} };
  await openReports({ templates: [template], confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  const writes = [];
  request.mockImplementation(async (url, options) => {
    if (options?.method === 'POST' || options?.method === 'PUT') writes.push({ url, body: options.data });
    if (url.endsWith('/reports/rankings/options')) return { data: ['product_code', 'sales_channel'] };
    if (url.endsWith('/reports/outline/suggest')) return previewResponse(options.data);
    return prior(url, options);
  });
  await choosePerspective('销售板块');
  fireEvent.mouseDown(screen.getByRole('combobox', { name: '沿用模板' }));
  fireEvent.click(await screen.findByTitle('订单月报 v2'));
  const title = screen.getByRole('textbox', { name: '章节标题' });
  const product = await screen.findByRole('checkbox', { name: '商品 · 营业收入' });
  await startPreview();
  const preview = within(await screen.findByRole('region', { name: '大纲变更预览' }));
  expect(writes).toEqual([{ url: expect.stringMatching(/\/reports\/outline\/suggest$/), body: {
    perspective: 'SALES', period: '2026-11', datasetVersionId: 31, templateId: 7, templateVersion: 2,
    current: orderDraft, instruction: sampleInstruction,
  } }]);
  expect(preview.getByText(/2026-11.*#31/)).toBeTruthy();
  expect(preview.getByText(/第 1 章.*订单价值/)).toBeTruthy();
  expect(preview.getByText(/第 1 章.*客单表现/)).toBeTruthy();
  expect(preview.getByText(/商品.*营业收入.*前 5 名/)).toBeTruthy();
  expect(title.value).toBe('');
  expect(product.checked).toBe(false);
  fireEvent.click(screen.getByRole('button', { name: '取消建议' }));
  expect(screen.queryByRole('region', { name: '大纲变更预览' })).toBeNull();
  expect(title.value).toBe('');
  expect(product.checked).toBe(false);
  expect(writes).toHaveLength(1);
  await startPreview();
  expect(writes).toHaveLength(2);
  const retry = within(await screen.findByRole('region', { name: '大纲变更预览' }));
  fireEvent.click(retry.getByRole('button', { name: '应用到本次大纲' }));
  expect(await screen.findByDisplayValue('客单表现')).toBe(title);
  expect(product.checked).toBe(true);
  expect(screen.getByRole('spinbutton', { name: /商品.*营业收入.*排名数量/ }).value).toBe('5');
  expect(screen.getByText('已选 1 / 5 章')).toBeTruthy();
  expect(screen.queryByRole('region', { name: '已确认大纲' })).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  const confirmed = within(await screen.findByRole('region', { name: '已确认大纲' }));
  expect(confirmed.getByText('客单表现')).toBeTruthy();
  expect(confirmed.getByText(/商品.*营业收入.*前 5 名/)).toBeTruthy();
  expect(writes.every(({ url }) => /\/reports\/outline\/(suggest|confirm)$/.test(url))).toBe(true);
  expect(writes.at(-1).body.salesRankings).toEqual([productTopFive]);
  expect(template.sectionTitles).toEqual({});
});

test('outline assistant synchronizes additions, removals, position, titles and a changed ranking with further manual edits', async () => {
  await openReports({ confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  const changed = {
    sections: ['PRODUCT_CONTRIBUTION', 'ORDER_VALUE', 'SALES_REVIEW'],
    sectionTitles: { ORDER_VALUE: '客单表现' },
    salesRankings: [{ ...productTopFive, dimension: 'sales_channel', limit: 3 }],
  };
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) return { data: ['product_code', 'sales_channel'] };
    if (url.endsWith('/reports/outline/suggest')) return previewResponse(options.data, changed);
    return prior(url, options);
  });
  await choosePerspective('销售板块');
  const checks = within(screen.getByRole('group', { name: '章节大纲' }));
  fireEvent.click(checks.getByRole('checkbox', { name: '商品贡献' }));
  fireEvent.click(await screen.findByRole('checkbox', { name: '商品 · 营业收入' }));
  await startPreview('只保留订单价值和跨月复盘，订单价值改名为客单表现，首章增加商品贡献，收入改为渠道前三');
  const changes = within(await screen.findByRole('region', { name: '大纲变更预览' }));
  expect(changes.getByText(/当前 4 章.*建议 3 章/)).toBeTruthy();
  expect(changes.getByText(/第 1 章.*商品贡献/)).toBeTruthy();
  expect(changes.getByText(/第 1 章.*收入与预算/)).toBeTruthy();
  expect(changes.getByText(/商品.*前 5 名/)).toBeTruthy();
  expect(changes.getByText(/销售渠道.*前 3 名/)).toBeTruthy();
  fireEvent.click(changes.getByRole('button', { name: '应用到本次大纲' }));
  await screen.findByText('已选 3 / 5 章');
  expect(checks.getByText('客单表现')).toBeTruthy();
  expect(screen.getByRole('checkbox', { name: '商品 · 营业收入' }).checked).toBe(false);
  expect(screen.getByRole('spinbutton', { name: /销售渠道.*营业收入.*排名数量/ }).value).toBe('3');
  fireEvent.click(checks.getByRole('checkbox', { name: '跨月复盘与建议' }));
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  const confirmed = within(await screen.findByRole('region', { name: '已确认大纲' }));
  expect(confirmed.getAllByRole('listitem').map((item) => item.textContent)).toEqual(['商品贡献', '客单表现']);
  expect(confirmed.getByText(/销售渠道.*前 3 名/)).toBeTruthy();
});

test('outline assistant invalidates previews on edits and template changes, and ignores replies after month or perspective changes', async () => {
  const template = { id: 12, name: '销售模板', sections: ['ORDER_VALUE'], version: 3, perspective: 'SALES',
    scope: 'ALL', status: 'PUBLISHED', sectionTitles: { ORDER_VALUE: '原版标题' } };
  await openReports({ templates: [template] });
  const prior = request.getMockImplementation();
  const pending = Promise.withResolvers();
  let delayed = false;
  let delayedRequest;
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) return { data: ['product_code'] };
    if (url.endsWith('/reports/outline/suggest')) {
      if (!delayed) return previewResponse(options.data);
      delayedRequest = options.data;
      return pending.promise;
    }
    return prior(url, options);
  });
  fireEvent.click(screen.getByText('销售板块'));
  await screen.findByText('商品 · 营业收入');
  await startPreview();
  await screen.findByText('应用到本次大纲');
  fireEvent.change(screen.getByLabelText('章节标题'), { target: { value: '手动标题' } });
  expect(screen.queryByText('应用到本次大纲')).toBeNull();
  fireEvent.click(screen.getByText('预览调整'));
  await screen.findByText('应用到本次大纲');
  fireEvent.mouseDown(screen.getByLabelText('沿用模板'));
  fireEvent.click(await screen.findByTitle('销售模板 v3'));
  expect(screen.queryByText('应用到本次大纲')).toBeNull();
  expect(screen.getByDisplayValue('原版标题')).toBeTruthy();
  delayed = true;
  await startPreview();
  expect(delayedRequest.templateId).toBe(12);
  await chooseOctober();
  expect(screen.queryByText('取消建议')).toBeNull();
  fireEvent.click(screen.getByText('制造部'));
  fireEvent.click(screen.getByText('销售板块'));
  await act(async () => pending.resolve(previewResponse(delayedRequest)));
  expect(screen.queryByText('应用到本次大纲')).toBeNull();
  expect(screen.queryByText('客单表现')).toBeNull();
  expect(screen.getByText('已选 5 / 5 章')).toBeTruthy();
  expect(screen.getByLabelText('业务月').textContent).toBe('2026-11');
});

test('outline assistant uses the explicitly selected historical template rather than the latest template or an unbound draft', async () => {
  const template = { id: 7, name: '销售月报', version: 2, perspective: 'SALES', scope: 'ALL',
    status: 'PUBLISHED', sections: ['SALES_REVIEW'], sectionTitles: {} };
  const historical = { ...template, id: 4, version: 1, sections: ['ORDER_VALUE'], sectionTitles: { ORDER_VALUE: '原版客单' } };
  await openReports({ templates: [template] });
  const prior = request.getMockImplementation();
  let submitted;
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) return { data: ['product_code'] };
    if (url.endsWith('/report-templates/7/versions')) return { data: [template, historical] };
    if (url.endsWith('/reports/outline/suggest')) {
      submitted = options.data;
      return previewResponse(options.data);
    }
    return prior(url, options);
  });
  fireEvent.click(screen.getByText('销售板块'));
  fireEvent.mouseDown(screen.getByLabelText('沿用模板'));
  fireEvent.click(await screen.findByTitle('销售月报 v2'));
  await startPreview();
  await screen.findByText('应用到本次大纲');
  fireEvent.click(screen.getByText('模板版本历史'));
  const dialog = within(await screen.findByRole('dialog'));
  fireEvent.click(dialog.getAllByText('沿用此版本')[1]);
  expect(screen.queryByText('应用到本次大纲')).toBeNull();
  await startPreview();
  await screen.findByText('应用到本次大纲');
  expect(submitted.templateId).toBe(4);
  expect(submitted.templateVersion).toBe(1);
  expect(submitted.current).toEqual({ ...orderDraft, sectionTitles: historical.sectionTitles });
  expect(screen.getByDisplayValue('原版客单')).toBeTruthy();
});

test('outline assistant never applies a stale revalidation, even if the user changes the version and then changes back', async () => {
  const items = [{ period: '2026-11', datasetVersionId: null, rowCount: null, asOf: null, versions: [
    { id: 31, version: 'v-first', asOf: '2026-11-30', rowCount: 11 },
    { id: 39, version: 'v-revised', asOf: '2026-11-26', rowCount: 5 },
  ] }];
  const apply = Promise.withResolvers();
  let submitted;
  await openReports({ items, confirm: (body) => { submitted = body; return apply.promise; } });
  const prior = request.getMockImplementation();
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) return { data: ['product_code'] };
    if (url.endsWith('/reports/outline/suggest')) return previewResponse(options.data);
    return prior(url, options);
  });
  fireEvent.click(screen.getByText('销售板块'));
  expect(screen.queryByLabelText('大纲调整要求')).toBeNull();
  const pickVersion = async (name) => {
    fireEvent.mouseDown(screen.getByLabelText('已发布数据版本'));
    fireEvent.click(await screen.findByTitle(name));
    await screen.findByText('商品 · 营业收入');
  };
  await pickVersion(/v-first/);
  await startPreview();
  fireEvent.click(await screen.findByText('应用到本次大纲'));
  expect(submitted.datasetVersionId).toBe(31);
  await pickVersion(/v-revised/);
  await pickVersion(/v-first/);
  await act(async () => apply.resolve({ data: { ...submitted, scope: 'ALL' } }));
  expect(screen.getByText('已选 5 / 5 章')).toBeTruthy();
  expect(screen.queryByText('客单表现')).toBeNull();
  expect(screen.queryByText('应用到本次大纲')).toBeNull();
});

test('outline assistant keeps manual editing available on timeout, disabled AS, invalid preview, or a retired release', async () => {
  await openReports({ confirm: () => { throw { response: { status: 400 } }; } });
  const prior = request.getMockImplementation();
  let failure = 'AS_TIMEOUT';
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) return { data: ['product_code'] };
    if (url.endsWith('/reports/outline/suggest')) {
      if (failure === 'mismatch') return previewResponse({ ...options.data, datasetVersionId: 999 });
      if (failure) throw { response: { status: 503, data: { message: failure } } };
      return previewResponse(options.data);
    }
    return prior(url, options);
  });
  fireEvent.click(screen.getByText('销售板块'));
  await screen.findByText('商品 · 营业收入');
  await startPreview();
  expect(await screen.findByText(/大纲建议超时/)).toBeTruthy();
  for (const [code, message] of [['AS_NOT_CONFIGURED', /尚未配置获授权的大纲助手/],
    ['AS_INVALID_BODY', /未识别到可用的变更/], ['mismatch', /未能核实大纲建议/]]) {
    failure = code;
    fireEvent.click(screen.getByText('预览调整'));
    expect(await screen.findByText(message)).toBeTruthy();
    expect(screen.queryByText('应用到本次大纲')).toBeNull();
  }
  failure = '';
  fireEvent.click(screen.getByText('预览调整'));
  fireEvent.click(await screen.findByText('应用到本次大纲'));
  expect(await screen.findByText(/大纲、模板或数据版本不可用/)).toBeTruthy();
  expect(screen.queryByText('客单表现')).toBeNull();
  expect(screen.getByText('已选 5 / 5 章')).toBeTruthy();
  fireEvent.click(screen.getByText('商品贡献'));
  expect(screen.getByText('已选 4 / 5 章')).toBeTruthy();
});

const reviewed = {
  id: 72, metricCode: 'AOV', packCode: 'manufacturing', metricVersion: '1.0.0',
  datasetVersionId: 31, period: '2026-11', asOf: '2026-11-30', scopeType: 'ALL',
  value: 6939, numerator: 69390, denominator: 10, unit: 'CNY/ORDER', status: 'COMPUTED',
};

function SeedIncludedResult() {
  const { includeResult } = useReportSelection();
  useEffect(() => {
    includeResult(reviewed, 'SALES');
  }, [includeResult]);
  return null;
}

async function selectOrderValue() {
  await choosePerspective('销售板块');
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  fireEvent.click(screen.getByRole('checkbox', { name: '订单价值' }));
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  return within(await screen.findByRole('region', { name: '已确认大纲' }));
}

test('sales order value uses the reviewed AOV, opens verified HTML and reopens after a preview failure without rebuilding', async () => {
  await openReports({ confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  const submitted = [];
  let previewFailed = false;
  const snapshot = (status: string) => ({
    id: 52, status, scope: 'ALL', period: '2026-11', sections: ['ORDER_VALUE'], reviewStatus: 'DRAFT',
    jsonBody: JSON.stringify({
      perspective: 'SALES', metrics: [{ ...reviewed, code: 'AOV', resultId: 72 }],
      chapter: { status: status === 'GENERATING' ? 'PENDING' : 'VERIFIED' },
    }),
  });
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/pack-metrics/performance')) return { data: [reviewed] };
    if (url.endsWith('/reports/generate')) {
      submitted.push(options.data);
      return { data: snapshot('GENERATING') };
    }
    if (url.endsWith('/reports/52')) return { data: snapshot('DRAFT') };
    if (url.endsWith('/reports/52/html')) {
      if (!previewFailed) {
        previewFailed = true;
        throw new Error('Preview interrupted');
      }
      return '<h1>订单价值</h1><p>6,939 元/单</p>';
    }
    if (url.endsWith('/reports') && submitted.length) return { data: [snapshot('DRAFT')] };
    return prior(url, options);
  });
  const outline = await selectOrderValue();
  expect(await outline.findByText(/69,390.*10.*6,939.*#72/)).toBeTruthy();
  const generate = outline.getByRole('button', { name: '生成订单价值月报' });
  fireEvent.click(generate);
  fireEvent.click(generate);
  const reload = await outline.findByRole('button', { name: '重新读取报告' }, { timeout: 3500 });
  fireEvent.click(reload);
  const frame = await screen.findByTitle('报告内容');
  expect(frame.getAttribute('sandbox')).toBe('');
  expect(frame.getAttribute('srcdoc')).toContain('6,939 元/单');
  expect(screen.getByRole('button', { name: /AOV.*#72/ })).toBeTruthy();
  expect(submitted).toEqual([expect.objectContaining({
    period: '2026-11', datasetVersionId: 31, perspective: 'SALES', scope: 'ALL',
    sections: ['ORDER_VALUE'], metricResultIds: [72], requestId: expect.any(String), packCode: 'manufacturing',
  })]);
});

test('manufacturing accepts cost and expense rules, orders pinned facts and opens only the selected ledger', async () => {
  await openReports({ confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  const cost = { dimension: 'product_code', metricCode: 'DIRECT_COST', limit: 5 };
  const expense = { dimension: 'expense_category', metricCode: 'VARIABLE_COST', limit: 6 };
  const direct = { ...reviewed, metricCode: cost.metricCode, id: 81, value: 47552, unit: 'CNY', basis: { sourceVersionIds: { cost: 9 } } };
  const variable = { ...reviewed, metricCode: expense.metricCode, id: 82, value: 7500, unit: 'CNY', basis: { sourceVersionIds: { expense: 10 } } };
  const submissions = [];
  const lookups = [];
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) {
      return { data: [options.params.kind === 'cost' ? cost.dimension : expense.dimension] };
    }
    if (url.endsWith('/reports/outline/suggest')) {
      return previewResponse(options.data, { ...options.data.current, costRankings: [cost], expenseRankings: [expense] });
    }
    if (url.endsWith('/pack-metrics/performance')) return { data: [variable, direct] };
    if (url.endsWith('/reports/generate')) {
      submissions.push(options.data);
      return { data: {
        id: 79, period: '2026-11', scope: 'ALL', status: 'DRAFT', sections: ['COST_COMPONENTS'],
        jsonBody: JSON.stringify({
          perspective: 'MANUFACTURING', period: '2026-11', chapter: { status: 'VERIFIED' },
          metrics: [direct, variable].map((fact) => ({ ...fact, code: fact.metricCode, resultId: fact.id })),
          costRankings: [{ rule: cost, costVersionId: 9, groups: [{ key: 'Part-A', value: 39000,
            materialCost: 27000, laborCost: 3000, manufacturingOverhead: 9000, rowCount: 2, status: 'COMPUTED' }] }],
          expenseRankings: [{ rule: expense, expenseVersionId: 10, groups: [{ key: 'after_sales_expense',
            value: 600, rowCount: 2, status: 'COMPUTED' }] }],
        }),
      } };
    }
    if (url.endsWith('/reports/79/html')) return '<h1>成本与费用结构</h1>';
    if (url.endsWith('/reports/79/rankings/1/groups/1/rows')) {
      lookups.push(options.params.kind);
      if (options.params.kind === 'cost') throw { response: { status: 403 } };
      return { data: { reportId: 79, datasetVersionId: 31, expenseVersionId: 10, period: '2026-11',
        page: 1, size: 20, total: 2, key: 'after_sales_expense', rule: expense,
        source: { fileName: 'ledger.xlsx', sheetName: 'Expenses' }, rows: [
          { rowNo: 6, subject: '售后费用', type: '可变', amount: 100 },
          { rowNo: 7, subject: '售后费用', type: '可变', amount: 500 },
        ] } };
    }
    return prior(url, options);
  });
  await choosePerspective('制造部');
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  fireEvent.click(screen.getByRole('checkbox', { name: '料工费拆解' }));
  const product = await screen.findByRole('checkbox', { name: '产品 · 直接成本' });
  fireEvent.click(product);
  await startPreview('增加费用科目前六名');
  const preview = within(await screen.findByRole('region', { name: '大纲变更预览' }));
  expect(preview.getByText(/费用科目.*可变成本.*前 6 名/)).toBeTruthy();
  fireEvent.click(preview.getByRole('button', { name: '应用到本次大纲' }));
  await screen.findByRole('spinbutton', { name: /费用科目.*可变成本.*排名数量/ });
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  const confirmed = within(await screen.findByRole('region', { name: '已确认大纲' }));
  expect(confirmed.getByText(/产品.*直接成本.*前 5 名/)).toBeTruthy();
  fireEvent.click(await confirmed.findByRole('button', { name: '生成成本费用月报' }));
  expect(await confirmed.findByText('成本与费用章节已核验并保存。')).toBeTruthy();
  expect(submissions).toEqual([expect.objectContaining({ scope: 'ALL', metricResultIds: [81, 82],
    perspective: 'MANUFACTURING', costRankings: [cost], expenseRankings: [expense] })]);
  expect(lookups).toEqual([]);
  fireEvent.click(confirmed.getByRole('button', { name: '售后入账' }));
  const details = within(await screen.findByRole('dialog'));
  expect(details.getByText('费用原行')).toBeTruthy();
  expect(await details.findByText(/2026-11.*#31.*ledger.xlsx.*Expenses.*#10/)).toBeTruthy();
  expect(details.getByText('100')).toBeTruthy();
  expect(details.getByText('500')).toBeTruthy();
  fireEvent.click(details.getByRole('button', { name: 'Close' }));
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  fireEvent.click(confirmed.getByRole('button', { name: 'Part-A' }));
  expect(await screen.findByText('当前身份无权查看成本原行。')).toBeTruthy();
  expect(screen.queryByText('500')).toBeNull();
  expect(lookups).toEqual(['expense', 'cost']);
});

test('an included metric seeds the matching perspective and preserves its result identity through confirmation', async () => {
  const submitted: Record<string, unknown>[] = [];
  await openReports({
    seed: true,
    confirm: (body) => {
      submitted.push(body);
      return { data: { ...body, scope: 'ALL' } };
    },
  });
  const summary = await screen.findByText(/2026-11.*AOV.*#72.*#31/);
  expect(summary).toBeTruthy();
  expect(
    (screen.getByRole('radio', { name: '销售板块' }) as HTMLInputElement).checked,
  ).toBe(true);
  expect(
    (screen.getByRole('checkbox', { name: '订单价值' }) as HTMLInputElement).checked,
  ).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  await screen.findByRole('region', { name: '已确认大纲' });
  expect(submitted).toEqual([
    expect.objectContaining({
      period: '2026-11',
      datasetVersionId: 31,
      perspective: 'SALES',
      sections: ['ORDER_VALUE'],
      metricResultIds: [72],
    }),
  ]);
});

test('withdrawing an included metric removes it from the outline and does not submit a report', async () => {
  const submitted: Record<string, unknown>[] = [];
  await openReports({
    seed: true,
    confirm: (body) => {
      submitted.push(body);
      return { data: { ...body, scope: 'ALL' } };
    },
  });
  expect(await screen.findByText(/AOV.*#72/)).toBeTruthy();
  const saved = {
    id: 67, status: 'DRAFT', period: '2026-11', datasetVersionId: 31,
    scope: 'ALL', perspective: 'SALES', sections: ['ORDER_VALUE'],
    sectionTitles: { ORDER_VALUE: 'Original order value' },
    jsonBody: JSON.stringify({ metrics: [{ ...reviewed, code: 'AOV', resultId: 72 }] }),
  };
  const prior = request.getMockImplementation();
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports') && options.method === 'GET') return { data: [saved] };
    if (url.endsWith('/reports/67')) return { data: saved };
    if (url.endsWith('/reports/67/html')) return '<p>Original order value #72</p>';
    return prior(url, options);
  });
  const history = within(screen.getByRole('region', { name: '月报历史' }));
  fireEvent.click(history.getByRole('button', { name: /刷\s*新/ }));
  expect(await history.findByText('Original order value')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '撤回' }));
  expect(screen.queryByText(/AOV.*#72/)).toBeNull();
  fireEvent.click(history.getByRole('button', { name: '查看' }));
  const archived = within(await screen.findByRole('dialog'));
  expect(archived.getByTitle('报告内容').getAttribute('srcdoc')).toContain('Original order value #72');
  expect(archived.getByRole('button', { name: /AOV.*#72/ })).toBeTruthy();
  expect(submitted).toHaveLength(0);
});

test('sales rankings are offered by published fields and the confirmed month, metric and limit cannot go stale', async () => {
  await openReports({ confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) {
      return { data: options.params.datasetVersionId === 31 ? ['sales_channel'] : ['product_code'] };
    }
    return prior(url, options);
  });
  await choosePerspective('销售板块');
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  fireEvent.click(screen.getByRole('checkbox', { name: '订单价值' }));
  const choice = await screen.findByRole('checkbox', { name: '销售渠道 · 退款率（金额）' }, { timeout: 3500 });
  expect(screen.queryByRole('checkbox', { name: '商品 · 营业收入' })).toBeNull();
  fireEvent.click(choice);
  const limit = screen.getByRole('spinbutton', { name: /销售渠道.*退款率.*排名数量/ });
  fireEvent.change(limit, { target: { value: '3' } });
  const confirm = screen.getByRole('button', { name: '确认大纲' });
  fireEvent.click(confirm);
  const preview = within(await screen.findByRole('region', { name: '已确认大纲' }));
  expect(preview.getByText(/2026-11.*销售渠道.*退款率.*前 3 名/)).toBeTruthy();
  fireEvent.change(limit, { target: { value: '4' } });
  expect(screen.queryByRole('region', { name: '已确认大纲' })).toBeNull();
  await chooseOctober();
  expect(await screen.findByRole('checkbox', { name: '商品 · 营业收入' })).toBeTruthy();
  expect(screen.queryByRole('checkbox', { name: '销售渠道 · 退款率（金额）' })).toBeNull();
  expect(confirm.disabled).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: '移除不可用排名' }));
  expect(confirm.disabled).toBe(false);
});

test('frozen sales groups open their paid rows on demand and recheck detail rights in history', async () => {
  const rule = { metricCode: 'REFUND_RATE', dimension: 'sales_channel', limit: 5 };
  const template = {
    id: 7, name: '渠道复核', version: 2, perspective: 'SALES', sections: ['ORDER_VALUE'],
    scope: 'ALL', status: 'PUBLISHED', displayParams: { salesRankings: [rule] },
  };
  await openReports({ templates: [template], confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  const snapshot = {
    id: 58, status: 'DRAFT', scope: 'ALL', period: '2026-11', sections: ['ORDER_VALUE'], reviewStatus: 'DRAFT',
    jsonBody: JSON.stringify({
      period: '2026-11', perspective: 'SALES', chapter: { status: 'VERIFIED' },
      metrics: [{ ...reviewed, code: 'AOV', resultId: 72, basis: { sourceVersionIds: { sales: 16 } } }],
      salesRankings: [{ rule, salesVersionId: 16, unit: 'RATIO', metricVersion: '1.0.0', groups: [
        { key: 'North', rowCount: 2, grossGmv: 1000, refundAmount: 10, value: 0.01, status: 'COMPUTED' },
        { key: 'West', rowCount: 1, grossGmv: 0, refundAmount: 0, value: null, status: 'NOT_CALCULABLE' },
      ] }],
    }),
  };
  let generated = false;
  let authorized = true;
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/reports/rankings/options')) return { data: ['sales_channel'] };
    if (url.endsWith('/pack-metrics/performance')) return { data: [reviewed] };
    if (url.endsWith('/reports/generate')) {
      expect(options.data.salesRankings).toEqual([rule]);
      generated = true;
      return { data: snapshot };
    }
    if (url.endsWith('/reports') && generated) return { data: [snapshot] };
    if (url.endsWith('/reports/58')) return { data: snapshot };
    if (url.endsWith('/reports/58/html')) return '<table><tr><td>North</td><td>1.00%</td></tr></table>';
    if (url.endsWith('/reports/58/rankings/1/groups/1/orders')) {
      if (!authorized) throw Object.assign(new Error('denied'), { response: { status: 403 } });
      return { data: { reportId: 58, period: '2026-11', datasetVersionId: 31, salesVersionId: 16, rule, key: 'North', orders: [
        { rowNo: 2, orderNo: 'private-A', grossGmv: 100, refundAmount: 10 },
        { rowNo: 3, orderNo: 'private-B', grossGmv: 900, refundAmount: 0 },
      ] } };
    }
    return prior(url, options);
  });
  await choosePerspective('销售板块');
  fireEvent.mouseDown(screen.getByRole('combobox', { name: '沿用模板' }));
  fireEvent.click(await screen.findByTitle('渠道复核 v2'));
  expect((await screen.findByRole('checkbox', { name: '销售渠道 · 退款率（金额）' })).checked).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  const confirmed = within(await screen.findByRole('region', { name: '已确认大纲' }));
  fireEvent.click(await confirmed.findByText('生成订单价值月报'));
  const north = await confirmed.findByRole('button', { name: 'North' });
  expect(screen.getByText('1.00%')).toBeTruthy();
  expect(screen.getByText(/不可计算.*GMV/)).toBeTruthy();
  expect(screen.queryByText('private-A')).toBeNull();
  fireEvent.click(north);
  const rows = within(await screen.findByRole('dialog'));
  expect(rows.getByText('North · 支付订单')).toBeTruthy();
  expect(await rows.findByText('private-A')).toBeTruthy();
  expect(rows.getByText('private-B')).toBeTruthy();
  expect(rows.getByText(/2026-11.*#31.*#16/)).toBeTruthy();
  fireEvent.click(rows.getByRole('button', { name: 'Close' }));
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  authorized = false;
  const reports = within(screen.getByRole('region', { name: '月报历史' }));
  fireEvent.click(await reports.findByRole('button', { name: '查看' }));
  const history = within(await screen.findByRole('dialog'));
  expect(history.getByText('报告内容')).toBeTruthy();
  fireEvent.click(await history.findByRole('button', { name: 'North' }));
  expect(await screen.findByText('当前身份无权查看订单明细。')).toBeTruthy();
  expect(screen.queryByText('private-A')).toBeNull();
});

test('missing facts need calculation and failed AS verification never presents a review action or a successful report', async () => {
  await openReports({ confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  let failed;
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/pack-metrics/performance')) return { data: [] };
    if (url.endsWith('/pack-metrics/AOV/execute')) {
      expect(options.params).toEqual({ period: '2026-11', datasetVersionId: 31, packCode: 'manufacturing' });
      return { data: reviewed };
    }
    if (url.endsWith('/reports/generate')) {
      failed = {
        id: 53, status: 'FAILED', scope: 'ALL', period: '2026-11', sections: ['ORDER_VALUE'], reviewStatus: 'DRAFT',
        jsonBody: JSON.stringify({
          perspective: 'SALES', metrics: [{ ...reviewed, code: 'AOV', resultId: 72 }],
          chapter: { status: 'FAILED', error: 'AS_INVALID_CITATION' },
        }),
      };
      return { data: failed };
    }
    if (url.endsWith('/reports') && failed) return { data: [failed] };
    return prior(url, options);
  });
  const outline = await selectOrderValue();
  expect(outline.queryByRole('button', { name: '生成订单价值月报' })).toBeNull();
  fireEvent.click(await outline.findByRole('button', { name: '核算本月客单价' }));
  fireEvent.click(await outline.findByRole('button', { name: '生成订单价值月报' }));
  expect(await outline.findByText('章节引用与已核算事实不一致。')).toBeTruthy();
  expect(await screen.findByRole('button', { name: '查看' })).toBeTruthy();
  expect(screen.queryByRole('button', { name: '提交评审' })).toBeNull();
  expect(screen.queryByTitle('报告内容')).toBeNull();
  fireEvent.change(screen.getByRole('textbox', { name: '章节标题' }), { target: { value: '复核' } });
  expect(screen.queryByRole('region', { name: '已确认大纲' })).toBeNull();
});

test('a failed chapter alert clears when a retry succeeded through the API and the editor reloads', async () => {
  await openReports({ confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  const failed = {
    id: 53, status: 'FAILED', scope: 'ALL', period: '2026-11', sections: ['ORDER_VALUE'], reviewStatus: 'DRAFT',
    jsonBody: JSON.stringify({
      perspective: 'SALES', metrics: [{ ...reviewed, code: 'AOV', resultId: 72 }],
      chapter: { status: 'FAILED', error: 'AS_INVALID_CITATION' },
    }),
  };
  const verified = {
    ...failed, status: 'DRAFT',
    jsonBody: JSON.stringify({
      perspective: 'SALES', metrics: [{ ...reviewed, code: 'AOV', resultId: 72 }],
      chapter: { status: 'VERIFIED' },
    }),
  };
  // The retry succeeds through the API independently of the editor button; the editor must re-read it.
  let retried = false;
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/pack-metrics/performance')) return { data: [reviewed] };
    if (url.endsWith('/reports/generate')) return { data: failed };
    if (url.endsWith('/reports/53')) return { data: retried ? verified : failed };
    if (url.endsWith('/reports/53/html')) return '<h1>订单价值</h1><p>6,939 元/单</p>';
    if (url.endsWith('/reports') && options.method === 'GET') return { data: [retried ? verified : failed] };
    return prior(url, options);
  });
  const outline = await selectOrderValue();
  fireEvent.click(await outline.findByRole('button', { name: '生成订单价值月报' }));
  expect(await outline.findByText('章节引用与已核算事实不一致。')).toBeTruthy();
  expect(outline.queryByTitle('报告内容')).toBeNull();
  retried = true;
  fireEvent.click(outline.getByRole('button', { name: '重新读取报告' }));
  const frame = await outline.findByTitle('报告内容');
  expect(frame.getAttribute('srcdoc')).toContain('6,939 元/单');
  expect(outline.queryByText('章节引用与已核算事实不一致。')).toBeNull();
  // Full-page render plus a re-read needs headroom on a loaded runner; assertions are unchanged.
}, 60000);

test('a multi-version month requires an explicit selection and uses its exact cutoff for the order value', async () => {
  const items = [{ period: '2026-11', datasetVersionId: null, rowCount: null, asOf: null, versions: [
    { id: 31, version: 'v-old', asOf: '2026-11-30', rowCount: 11 },
    { id: 39, version: 'v-corrected', asOf: '2026-11-26', rowCount: 5 },
  ] }];
  await openReports({ items, confirm: (body) => ({ data: { ...body, scope: 'ALL' } }) });
  const prior = request.getMockImplementation();
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/pack-metrics/performance')) {
      expect(options.params.datasetVersionId).toBe(39);
      return { data: [{ ...reviewed, id: 88, datasetVersionId: 39, asOf: '2026-11-26', numerator: 300, denominator: 5, value: 60 }] };
    }
    return prior(url, options);
  });
  await choosePerspective('销售板块');
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  fireEvent.click(screen.getByRole('checkbox', { name: '订单价值' }));
  const confirm = screen.getByRole('button', { name: '确认大纲' });
  expect(confirm.disabled).toBe(true);
  fireEvent.mouseDown(screen.getByRole('combobox', { name: '已发布数据版本' }));
  fireEvent.click(await screen.findByTitle(/v-corrected/));
  fireEvent.click(confirm);
  expect(await screen.findByText(/300.*5.*60.*#88/)).toBeTruthy();
  expect(screen.getByText(/#39.*截止日 2026-11-26/)).toBeTruthy();
});

test('only three perspectives are offered and each opens its checked chapters in business order', async () => {
  await openReports();
  const views = screen.getAllByRole('radio');
  expect(views).toHaveLength(3);
  expect(views.every((view) => !view.checked)).toBe(true);
  expect(screen.getByRole('button', { name: '确认大纲' }).disabled).toBe(true);

  for (const [view, expected] of [
    [
      '企业综合',
      [
        '经营总览',
        '收入与利润分解',
        '预算达成',
        '订单与用户',
        '库存与履约',
        '重点变化与建议',
      ],
    ],
    [
      '销售板块',
      ['收入与预算', '订单价值', '退款与复购', '商品贡献', '跨月复盘与建议'],
    ],
    [
      '制造部',
      ['成本总览', '料工费拆解', '成本与毛利', '库存与拣货', '异常核实与建议'],
    ],
  ]) {
    await choosePerspective(view);
    const outline = within(screen.getByRole('group', { name: '章节大纲' }));
    const chapters = outline.getAllByRole('checkbox');
    expect(chapters).toHaveLength(expected.length);
    expected.forEach((name, i) => {
      expect(outline.getByRole('checkbox', { name, checked: true })).toBe(
        chapters[i],
      );
    });
    expect(
      screen.getByText(`已选 ${expected.length} / ${expected.length} 章`),
    ).toBeTruthy();
  }
  expect(screen.getByText(/企业口径/)).toBeTruthy();
  expect(screen.getByText(/材料、人工和制造费用/)).toBeTruthy();
  expect(screen.getByText(/不将仓储差异归因于制造部/)).toBeTruthy();
});

test('clear never restores defaults, selection counts update, and a new perspective starts fresh', async () => {
  await openReports();
  expect(screen.queryByRole('button', { name: '生成报告' })).toBeNull();
  await choosePerspective('销售板块');
  const confirm = screen.getByRole('button', { name: '确认大纲' });
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  expect(screen.getByText('已选 0 / 5 章')).toBeTruthy();
  expect(confirm.disabled).toBe(true);
  expect(screen.getByText('请至少选择一个章节。')).toBeTruthy();
  fireEvent.click(screen.getByRole('checkbox', { name: '商品贡献' }));
  expect(screen.getByText('已选 1 / 5 章')).toBeTruthy();
  expect(confirm.disabled).toBe(false);
  fireEvent.click(screen.getByRole('checkbox', { name: '订单价值' }));
  expect(screen.getByText('已选 2 / 5 章')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '全选' }));
  expect(screen.getAllByRole('checkbox', { checked: true })).toHaveLength(5);
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  await choosePerspective('企业综合');
  expect(screen.getAllByRole('checkbox', { checked: true })).toHaveLength(6);
  expect(screen.queryByRole('checkbox', { name: '商品贡献' })).toBeNull();
});

test('an empty, unversioned or undated business month cannot be confirmed', async () => {
  await openReports({
    items: [
      { ...months[0], rowCount: 0 },
      { ...months[1], datasetVersionId: null },
      { period: '2026-09', datasetVersionId: 29, rowCount: 1, asOf: null },
    ],
  });
  await choosePerspective('制造部');
  expect(screen.getByRole('combobox', { name: '月报业务月' }).disabled).toBe(
    true,
  );
  expect(screen.getByText('暂无有数据的业务月，请先发布数据。')).toBeTruthy();
  expect(screen.getByRole('button', { name: '确认大纲' }).disabled).toBe(true);
});

async function chooseOctober() {
  fireEvent.mouseDown(screen.getByRole('combobox', { name: '月报业务月' }));
  fireEvent.click(await screen.findByTitle('2026-10'));
}

test('a month edit keeps chapter order and updates the top month only after confirmation succeeds', async () => {
  const expected = {
    period: '2026-10',
    datasetVersionId: 24,
    perspective: 'SALES',
    sections: ['ORDER_VALUE', 'PRODUCT_CONTRIBUTION'],
  };
  const confirmed = Promise.withResolvers();
  await openReports({
    confirm: (body) => {
      expect(body).toEqual(expected);
      return confirmed.promise;
    },
  });
  await choosePerspective('销售板块');
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  fireEvent.click(screen.getByRole('checkbox', { name: '商品贡献' }));
  fireEvent.click(screen.getByRole('checkbox', { name: '订单价值' }));
  await chooseOctober();
  expect(screen.getByText('已选 2 / 5 章')).toBeTruthy();
  const topMonth = screen.getByLabelText('业务月');
  expect(topMonth.textContent).toBe('2026-11');
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  expect(topMonth.textContent).toBe('2026-11');
  confirmed.resolve({ data: { ...expected, scope: 'ALL' } });
  const preview = within(
    await screen.findByRole('region', { name: '已确认大纲' }),
  );
  expect(topMonth.textContent).toBe('2026-10');
  expect(preview.getByText(/2026-10.*销售板块.*2 章/)).toBeTruthy();
  expect(
    preview.getAllByRole('listitem').map((item) => item.textContent),
  ).toEqual(['订单价值', '商品贡献']);
  expect(preview.getByText(/尚未生成月报/)).toBeTruthy();
  await choosePerspective('制造部');
  expect(screen.queryByRole('region', { name: '已确认大纲' })).toBeNull();
});

test('switching views and clearing chapters invalidates a late confirmation even after switching back', async () => {
  const pending = Promise.withResolvers();
  await openReports({ confirm: () => pending.promise });
  const sales = screen.getByRole('radio', { name: '销售板块' });
  fireEvent.click(sales);
  await chooseOctober();
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  await choosePerspective('制造部');
  fireEvent.click(sales);
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  await act(async () =>
    pending.resolve({
      data: {
        period: '2026-10',
        datasetVersionId: 24,
        perspective: 'SALES',
        scope: 'ALL',
        sections: [
          'REVENUE_AND_BUDGET',
          'ORDER_VALUE',
          'REFUNDS_AND_REPURCHASE',
          'PRODUCT_CONTRIBUTION',
          'SALES_REVIEW',
        ],
      },
    }),
  );
  expect(screen.getByLabelText('业务月').textContent).toBe('2026-11');
  expect(screen.getByText('已选 0 / 5 章')).toBeTruthy();
  expect(screen.queryByRole('region', { name: '已确认大纲' })).toBeNull();
});

test('changing month invalidates a pending response and leaves the chapter selection intact', async () => {
  const pending = Promise.withResolvers();
  await openReports({ confirm: () => pending.promise });
  await choosePerspective('制造部');
  fireEvent.click(screen.getByRole('checkbox', { name: '料工费拆解' }));
  fireEvent.click(screen.getByRole('button', { name: '确认大纲' }));
  await chooseOctober();
  await act(async () =>
    pending.reject(new Error('Previous month is no longer available')),
  );
  expect(screen.getByText('已选 4 / 5 章')).toBeTruthy();
  expect(screen.queryByText(/未能确认大纲/)).toBeNull();
  expect(screen.getByLabelText('业务月').textContent).toBe('2026-11');
  expect(screen.getByRole('button', { name: '确认大纲' }).disabled).toBe(false);
});

test('does not expose the retired legacy report builder', async () => {
  await openReports();
  expect(
    screen.queryByText('旧版报告生成与模板（独立于月报大纲）'),
  ).toBeNull();
  expect(screen.getByText('章节大纲')).toBeTruthy();
  await choosePerspective('制造部');
  fireEvent.click(screen.getByRole('button', { name: '清空' }));
  expect(screen.getByText('已选 0 / 5 章')).toBeTruthy();
  expect(screen.getByRole('button', { name: '确认大纲' }).disabled).toBe(true);
});

test('applies a perspective template and previews version changes before saving', async () => {
  const templates = [
    {
      id: 7,
      templateKey: 'sales-template',
      name: '销售复盘',
      perspective: 'SALES',
      scope: 'ALL',
      sections: ['ORDER_VALUE', 'PRODUCT_CONTRIBUTION'],
      sectionTitles: { ORDER_VALUE: '订单价值改名' },
      displayParams: { rankLimit: 5 },
      version: 1,
      status: 'PUBLISHED',
    },
  ];
  const requests: { url: string; method?: string }[] = [];
  await openReports({ templates });
  const requestMock = request as jest.Mock;
  const original = requestMock.getMockImplementation();
  requestMock.mockImplementation(async (url, options) => {
    requests.push({ url, method: options?.method });
    return original?.(url, options);
  });

  await choosePerspective('销售板块');
  fireEvent.mouseDown(screen.getByRole('combobox', { name: '沿用模板' }));
  fireEvent.click(await screen.findByTitle('销售复盘 v1'));
  expect(screen.getByText('已选 2 / 5 章')).toBeTruthy();
  expect(
    (screen.getByRole('textbox', { name: '章节标题' }) as HTMLInputElement).value,
  ).toBe('订单价值改名');

  fireEvent.click(screen.getByRole('button', { name: '更新模板' }));
  const dialog = screen.getByRole('dialog');
  fireEvent.click(within(dialog).getByRole('button', { name: /保.*存/ }));
  expect(await within(dialog).findByText('章节顺序已调整')).toBeTruthy();
  expect(requests.some((item) => item.method === 'PUT')).toBe(false);

  fireEvent.click(within(dialog).getByRole('button', { name: /Cancel/ }));
  expect(screen.getByText('已选 2 / 5 章')).toBeTruthy();
});

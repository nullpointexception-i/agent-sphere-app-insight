/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    formatMessage: ({ id }: { id: string }, values: Record<string, unknown> = {}) => {
      const messages = require('@/locales/zh-CN').default;
      return String(messages[id] ?? id).replace(/\{(\w+)\}/g, (_, key) =>
        String(values[key] ?? ''),
      );
    },
  }),
}));

import { fireEvent, render, screen, within } from '@testing-library/react';
import {
  ChapterEvidenceEnterprise,
  ChapterFollowupEnterprise,
  ChapterMeasuresEnterprise,
} from '@/components/report/ChapterEnterpriseOperations';
import { ChapterSpecialty } from '@/components/report/ChapterSpecialty';
import {
  buildChartOption,
  EditableText,
  FactsTable,
  KpiRow,
  readableTableLayout,
} from '@/components/report/ReportBlocks';
import { ReportView } from '@/components/report/ReportView';
import {
  normalizeEnterpriseEvidenceChapter,
  normalizeEnterpriseFollowupChapter,
  normalizeEnterpriseMeasuresChapter,
} from '@/components/report/reportEnterpriseOps';
import { resolveCumulativePeriod } from '@/components/report/reportPeriod';
import type {
  ReportChapter,
  ReportChapterFacts,
  ReportIssue,
  ReportMeta,
  ReportSeries,
} from '@/services/reportApi';
import { parseSnapshot } from '@/services/reportApi';
beforeAll(() => {
  window.matchMedia = () => ({
    matches: false,
    addListener() {},
    removeListener() {},
    addEventListener() {},
    removeEventListener() {},
  });
  window.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
});

test('narrative edits are inert until editing is enabled and commit on blur', () => {
  const commits: string[] = [];
  const { container, rerender } = render(
    <EditableText
      text="经营利润 119.17 万元"
      onCommit={(next) => commits.push(next)}
      editable={false}
    />,
  );
  expect(screen.queryByRole('textbox')).toBeNull();
  const node = container.firstElementChild as HTMLElement;
  expect(node.getAttribute('contenteditable')).toBeNull();
  fireEvent.blur(node);
  expect(commits).toEqual([]);

  rerender(
    <EditableText
      text="经营利润 119.17 万元"
      onCommit={(next) => commits.push(next)}
      editable
    />,
  );
  expect(screen.getByRole('textbox').getAttribute('contenteditable')).toBe('true');
  fireEvent.input(node, { target: { textContent: '经营利润 120.00 万元' } });
  expect(commits).toEqual([]);
  fireEvent.blur(node);
  expect(commits).toEqual(['经营利润 120.00 万元']);
});

test('edit report button sits before print and only exposes the visible report narrative', () => {
  const meta: ReportMeta = {
    id: 21,
    period: '2026-12',
    perspective: 'dept_D00',
    scope: 'company',
    status: 'COMPLETED',
    datasetVersionId: 7,
    templateName: '经营月报',
    createdAt: '2026-12-24T08:00:00Z',
    createdByName: 'admin',
    jsonBody: JSON.stringify({
      period: '2026-12',
      perspectiveName: '企业综合',
      chapters: [
        {
          code: '01',
          componentKey: 'dept-1',
          title: '经营总览',
          shortTitle: '经营总览',
          status: 'VERIFIED',
          headline: '月度结论',
          analysis: '月度分析',
          recommendation: '改善建议',
          facts: null,
          error: null,
        },
      ],
    }),
  };
  const { container } = render(<ReportView meta={meta} token="token" />);
  const editButton = screen.getByRole('button', { name: '修改报告' });
  const printButton = screen.getByRole('button', { name: '打印 / 保存 PDF' });
  const root = container.querySelector('[data-insight-report-print-root]');

  expect(
    editButton.compareDocumentPosition(printButton) &
      Node.DOCUMENT_POSITION_FOLLOWING,
  ).toBeTruthy();
  expect(editButton.getAttribute('aria-pressed')).toBe('false');
  expect(root?.querySelectorAll('[contenteditable]')).toHaveLength(0);

  fireEvent.click(editButton);
  const finishButton = screen.getByRole('button', { name: '完成修改' });
  expect(finishButton.getAttribute('aria-pressed')).toBe('true');
  const editableNodes = Array.from(
    root?.querySelectorAll<HTMLElement>('[contenteditable="true"]') ?? [],
  );
  expect(editableNodes.map((node) => node.textContent)).toEqual([
    '月度结论',
    '月度分析',
    '改善建议',
  ]);
  const reporter = screen.getByPlaceholderText('汇报人署名（选填）');
  expect(reporter.tagName).toBe('INPUT');
  expect(screen.getAllByText('企业综合-经营月报')).toHaveLength(2);
  expect(screen.queryByText(/汇报人：/)).toBeNull();
  fireEvent.change(reporter, { target: { value: '张敏' } });
  expect(screen.getAllByText('汇报人：张敏')).toHaveLength(2);

  const headline = editableNodes[0];
  fireEvent.input(headline, { target: { textContent: '修改后的结论' } });
  fireEvent.blur(headline);
  expect(screen.getAllByText('修改后的结论')).toHaveLength(2);

  fireEvent.click(finishButton);
  expect(root?.querySelectorAll('[contenteditable]')).toHaveLength(0);
  expect(screen.getByRole('button', { name: '修改报告' })).toBeTruthy();
  expect(screen.getAllByText('修改后的结论')).toHaveLength(2);
});

test('legacy enterprise profit snapshot renders the prototype profit flow and cost detail', () => {
  const meta: ReportMeta = {
    id: 22,
    period: '2026-10',
    perspective: 'dept_D00',
    scope: 'company',
    status: 'COMPLETED',
    datasetVersionId: 7,
    templateName: '经营月报',
    createdAt: '2026-10-31T08:00:00Z',
    createdByName: 'admin',
    jsonBody: JSON.stringify({
      period: '2026-10',
      perspective: 'dept_D00',
      perspectiveName: '企业综合',
      chapters: [
        {
          code: '02',
          componentKey: 'dept-2',
          title: '利润与收入',
          shortTitle: '利润与收入',
          status: 'VERIFIED',
          headline: '经营利润 119.17 万元（按{object}分解）',
          analysis: '经营利润环比减少 5.76 万元。毛利环比减少 6.12 万元。',
          recommendation:
            '按产品核对净收入和销售成本，再对照费用明细与银行回款。',
          error: null,
          facts: {
            kpis: [
              {
                code: 'OP',
                label: '经营利润',
                value: 119.17,
                unit: '万元',
                delta: -5.76,
                deltaUnit: '万元',
                status: 'COMPUTED',
                reason: null,
                formulaSnapshot: null,
              },
              {
                code: 'GM',
                label: '毛利',
                value: 164.12,
                unit: '万元',
                delta: -6.12,
                deltaUnit: '万元',
                status: 'COMPUTED',
                reason: null,
                formulaSnapshot: null,
              },
            ],
            ribbon: [],
            series: [
              {
                title: '利润拆解',
                unit: '万元',
                labels: ['6月', '7月', '8月', '9月', '10月'],
                series: [
                  {
                    name: '净收入',
                    values: [300.81, 302.74, 306.08, 307.82, 303.17],
                  },
                  {
                    name: '销售成本',
                    values: [137.58, 137.58, 137.58, 137.58, 139.04],
                  },
                  {
                    name: '经营利润',
                    values: [123.06, 122.88, 123.16, 124.93, 119.17],
                  },
                ],
                drillSheet: '订单贡献核算',
              },
            ],
            tables: [
              {
                title: '利润变动拆解',
                columns: ['项目', '本月', '上月', '环比'],
                rows: [
                  ['净收入', '303.17', '307.82', '-4.65'],
                  ['销售成本', '139.04', '137.58', '1.46'],
                  ['渠道物流售后费', '28.66', '29.02', '-0.36'],
                  ['管理费用', '10.5', '10.5', '0'],
                  ['研发费用', '5.8', '5.8', '0'],
                  ['经营利润', '119.17', '124.93', '-5.76'],
                ],
                note: '万元',
              },
            ],
            issues: [],
            forecasts: [],
            cashWeeks: [],
            sources: ['月度数据版本 2026-10', '订单贡献核算'],
          },
        },
      ],
    }),
  };

  const { container } = render(<ReportView meta={meta} token="token" />);
  const reportRoot = container.querySelector<HTMLElement>(
    '[data-insight-report-print-root]',
  );
  const reportScreen = reportRoot?.querySelector<HTMLElement>(
    '.ant-card-body > div',
  );
  expect(reportScreen).not.toBeNull();
  const view = within(reportScreen as HTMLElement);

  expect(
    view.getByText('净收入 303.17 万元，经营利润率 39.31%'),
  ).toBeTruthy();
  expect(view.queryByText(/\{object\}/)).toBeNull();
  expect(view.queryByText('利润拆解')).toBeNull();
  expect(view.queryByText('利润变动拆解')).toBeNull();
  expect(view.queryByText(/规则命中/)).toBeNull();

  const cards = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>('[data-code]') ?? [],
  );
  expect(cards.map((card) => card.dataset.code)).toEqual([
    'OP',
    'OP_RATE',
    'REV',
    'COGS',
  ]);
  expect(within(cards[0]).getByText('环比减少 5.76 万元')).toBeTruthy();
  expect(
    within(cards[1]).getByText('环比减少 1.28 个百分点'),
  ).toBeTruthy();
  expect(within(cards[2]).getByText('按签收确认')).toBeTruthy();
  expect(within(cards[3]).getByText('按月结转')).toBeTruthy();

  expect(
    view.getByRole('heading', { name: '从收入到经营利润' }),
  ).toBeTruthy();
  const flowSteps = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>(
      '[data-insight-profit-flow-step]',
    ) ?? [],
  );
  expect(flowSteps).toHaveLength(3);
  expect(flowSteps[0].textContent).toContain('303.17');
  expect(flowSteps[0].textContent).toContain('确认净收入');
  expect(flowSteps[1].textContent).toContain('184');
  expect(flowSteps[1].textContent).toContain('减去成本及费用');
  expect(flowSteps[2].textContent).toContain('119.17');
  expect(flowSteps[2].textContent).toContain('经营利润');

  const costRows = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>(
      '[data-insight-profit-cost-row]',
    ) ?? [],
  );
  expect(costRows.map((row) => row.textContent)).toEqual([
    '销售成本139.04万元',
    '渠道物流售后费28.66万元',
    '管理费用10.5万元',
    '研发费用5.8万元',
  ]);
  expect(
    view.getByText(
      '毛利 164.12 万元，扣除渠道物流售后、管理和研发费用后形成经营利润。',
    ),
  ).toBeTruthy();
  expect(
    view.getByText('按产品核对净收入和销售成本，再对照费用明细与银行回款。'),
  ).toBeTruthy();
});

test('legacy enterprise target snapshot renders two-period actuals and empty-goal guidance', () => {
  const meta: ReportMeta = {
    id: 23,
    period: '2026-10',
    perspective: 'dept_D00',
    scope: 'company',
    status: 'COMPLETED',
    datasetVersionId: 7,
    templateName: '经营月报',
    createdAt: '2026-10-31T08:00:00Z',
    createdByName: 'admin',
    jsonBody: JSON.stringify({
      period: '2026-10',
      perspective: 'dept_D00',
      perspectiveName: '企业综合',
      metrics: {
        OP: {
          code: 'OP',
          name: '经营利润',
          value: 1191658.77,
          unit: '元',
          status: 'COMPUTED',
          reason: null,
          formulaSnapshot: 'formula-OP',
          previousValue: 1249254.44,
          targetValue: null,
          targetDirection: null,
          targetStatus: '未设',
        },
        OP_RATE: {
          code: 'OP_RATE',
          name: '经营利润率',
          value: 0.393071,
          unit: '比例',
          status: 'COMPUTED',
          reason: null,
          formulaSnapshot: 'formula-OP_RATE',
          previousValue: 0.405831,
          targetValue: null,
          targetDirection: null,
          targetStatus: '未设',
        },
      },
      chapters: [
        {
          code: '01',
          componentKey: 'dept-1',
          title: '经营总览',
          shortTitle: '经营总览',
          status: 'VERIFIED',
          headline: '经营总览',
          analysis: '',
          recommendation: '',
          error: null,
          facts: {
            kpis: [
              {
                code: 'OP',
                label: '经营利润',
                value: 119.17,
                unit: '万元',
                delta: -5.76,
                deltaUnit: '万元',
                status: 'COMPUTED',
                reason: null,
                formulaSnapshot: 'formula-OP',
              },
              {
                code: 'OP_RATE',
                label: '经营利润率',
                value: 39.31,
                unit: '%',
                delta: -1.28,
                deltaUnit: '个百分点',
                status: 'COMPUTED',
                reason: null,
                formulaSnapshot: 'formula-OP_RATE',
              },
            ],
            ribbon: [],
            series: [],
            tables: [],
            issues: [],
            forecasts: [],
            cashWeeks: [],
            sources: [],
          },
        },
        {
          code: '03',
          componentKey: 'dept-3',
          title: '年度收入与部门目标',
          shortTitle: '收入与目标',
          status: 'VERIFIED',
          headline: '目标对照：净收入 303.17 万元',
          analysis:
            '按产品核对净收入和销售成本，再对照费用明细与银行回款。',
          recommendation:
            '按产品核对净收入和销售成本，再对照费用明细与银行回款。',
          error: null,
          facts: {
            kpis: [
              {
                code: 'REV',
                label: '净收入',
                value: 303.17,
                unit: '万元',
                delta: -4.65,
                deltaUnit: '万元',
                status: 'COMPUTED',
                reason: null,
                formulaSnapshot: 'formula-REV',
              },
            ],
            ribbon: [],
            series: [],
            tables: [
              {
                title: '已登记年度目标',
                columns: ['指标', '目标值', '单位', '年度', '类型'],
                rows: [],
                note: '未登记年度目标，待补',
              },
              {
                title: '本月正式目标对照',
                columns: ['指标', '实际', '目标', '方向', '状态'],
                rows: [],
                note: '本月未设正式目标，不判达成',
              },
            ],
            issues: [],
            forecasts: [],
            cashWeeks: [],
            sources: ['月度数据版本 2026-10', '经营目标'],
          },
        },
      ],
    }),
  };

  const { container } = render(<ReportView meta={meta} token="token" />);
  const reportRoot = container.querySelector<HTMLElement>(
    '[data-insight-report-print-root]',
  );
  const reportScreen = reportRoot?.querySelector<HTMLElement>(
    '.ant-card-body > div',
  );
  const targetPanel = reportScreen?.querySelectorAll<HTMLElement>(
    '[role="tabpanel"]',
  )[1];
  expect(targetPanel).toBeTruthy();
  const view = within(targetPanel as HTMLElement);

  expect(view.getByText('目标偏差与考核依据')).toBeTruthy();
  expect(view.getByText('本月未登记考核目标，暂不评分')).toBeTruthy();
  expect(view.queryByText('已登记年度目标')).toBeNull();
  expect(view.queryByText('本月正式目标对照')).toBeNull();

  const cards = Array.from(
    targetPanel?.querySelectorAll<HTMLElement>('[data-code]') ?? [],
  );
  expect(cards.map((card) => card.dataset.code)).toEqual([
    'OP',
    'OP_RATE',
    'targets',
    'reviewed',
  ]);
  expect(within(cards[0]).getByText('环比减少 5.76 万元')).toBeTruthy();
  expect(
    within(cards[1]).getByText('环比减少 1.28 个百分点'),
  ).toBeTruthy();
  expect(cards[2].textContent).toContain('登记目标');
  expect(cards[2].textContent).toContain('0项');
  expect(cards[2].textContent).toContain('含上限指标');
  expect(cards[3].textContent).toContain('已复核');
  expect(cards[3].textContent).toContain('按登记版本');

  expect(view.getByText('已登记指标 · 两期实绩')).toBeTruthy();
  const actualRows = Array.from(
    targetPanel?.querySelectorAll<HTMLElement>(
      '[data-insight-target-actual-row]',
    ) ?? [],
  );
  expect(
    actualRows.map((row) =>
      Array.from(row.querySelectorAll('td')).map((cell) => cell.textContent),
    ),
  ).toEqual([
    ['经营利润（万元）', '119.17', '124.93', '-5.76'],
    ['经营利润率（%）', '39.31', '40.58', '-1.28 个百分点'],
  ]);
  expect(view.getByText('目标与复核')).toBeTruthy();
  expect(
    view.getByText(
      '登记目标或上限、责任人和权重后，再按复核版本判断达成情况。',
    ),
  ).toBeTruthy();
  expect(
    view.getByText(
      '当前无正式目标。月度变化仅供复盘，暂不评定达成率。',
    ),
  ).toBeTruthy();
  expect(
    view.getByText(
      '确认目标值、方向、适用期间和权重，再提交复核。按产品核对净收入和销售成本，再对照费用明细与银行回款。',
    ),
  ).toBeTruthy();
});

test('facts table renders frozen rows', () => {
  render(
    <FactsTable
      table={{
        title: '利润变动拆解',
        columns: ['项目', '本月', '上月', '环比'],
        rows: [['经营利润', '119.17', '124.93', '-5.76']],
        note: '万元',
      }}
    />,
  );
  expect(screen.getByText('利润变动拆解')).toBeTruthy();
  expect(screen.getByText('119.17')).toBeTruthy();
  expect(screen.getByText('-5.76')).toBeTruthy();
  expect(screen.getByRole('columnheader', { name: '本月' }).dataset.numeric).toBe(
    'true',
  );
  expect(screen.getByRole('columnheader', { name: '项目' }).dataset.numeric).toBeUndefined();
  expect(screen.getByRole('cell', { name: '119.17' }).dataset.numeric).toBe('true');
});

test('readable facts tables reserve a full column width for long text', () => {
  const table = {
    title: '大客户订单跟进',
    columns: [
      '客户编码',
      '产品编码',
      '实际收入（元）',
      '预算收入（元）',
      '达成率',
      '收入缺口（元）',
      '基准',
    ],
    rows: [
      [
        'C001',
        'P001',
        '528192',
        '607384',
        '86.96',
        '79226.88',
        '预算毛利+(实际量-预算量)×预算单位毛利+实际量×售价差+实际标准成本-实际成本',
      ],
    ],
    note: '',
  };
  const numeric = [false, false, true, true, true, true, false];
  const layout = readableTableLayout(table, numeric);
  expect(layout.longTextColumns).toEqual([
    false,
    false,
    false,
    false,
    false,
    false,
    true,
  ]);
  expect(layout.minWidth).toBeGreaterThan(700);

  const { container } = render(<FactsTable table={table} readable />);
  const rendered = container.querySelector<HTMLTableElement>('table');
  expect(rendered?.dataset.readable).toBe('true');
  expect(Number.parseFloat(rendered?.style.minWidth ?? '0')).toBe(
    layout.minWidth,
  );
  const header = screen.getByRole('columnheader', { name: '基准' });
  expect(header.dataset.longText).toBe('true');
  expect(
    screen.getByRole('cell', { name: table.rows[0][6] }).dataset.longText,
  ).toBe('true');
});

test('amount declines use risk tone while rate changes keep the neutral tone', () => {
  const { container } = render(
    <KpiRow
      kpis={[
        {
          code: 'OP',
          label: '经营利润',
          value: 116.97,
          unit: '万元',
          delta: -4.58,
          deltaUnit: '万元',
          status: 'COMPUTED',
          reason: null,
          formulaSnapshot: null,
        },
        {
          code: 'OP_RATE',
          label: '经营利润率',
          value: 38.22,
          unit: '%',
          delta: -1.5,
          deltaUnit: '个百分点',
          status: 'COMPUTED',
          reason: null,
          formulaSnapshot: null,
        },
      ]}
    />,
  );
  const cards = Array.from(
    container.querySelectorAll<HTMLElement>('[data-tone]'),
  );
  expect(cards.map((card) => card.dataset.tone)).toEqual(['risk', 'normal']);
  expect(screen.getByText('116.97')).toBeTruthy();
  expect(screen.getByText('环比 -4.58 万元')).toBeTruthy();
});

test('cumulative period labels resolve same-year and cross-year ranges', () => {
  expect(
    resolveCumulativePeriod(
      ['6月', '7月', '8月', '9月', '10月'],
      '2026-10',
    ),
  ).toEqual({ start: '2026-06', end: '2026-10' });
  expect(
    resolveCumulativePeriod(['11月', '12月', '1月'], '2027-01'),
  ).toEqual({ start: '2026-11', end: '2027-01' });
  expect(resolveCumulativePeriod(['第一季度', '第二季度'], '2026-10')).toBeNull();
});

test('snapshot parsing validates required fields', () => {
  expect(() => parseSnapshot('{}')).toThrow();
  const snapshot = parseSnapshot(
    JSON.stringify({
      period: '2026-10',
      perspective: 'dept_D00',
      perspectiveName: '企业综合',
      chapters: [{ code: '01', componentKey: 'dept-1', title: '经营总览', status: 'VERIFIED' }],
    }),
  );
  expect(snapshot.chapters).toHaveLength(1);
});


const seriesFixture = (chartType: string): ReportSeries => ({
  title: '测试图',
  unit: '万元',
  labels: ['预算毛利', '数量影响', '实际毛利'],
  series: [{ name: '毛利', values: [97, -5, 164] }],
  drillSheet: null,
  chartType,
});

test('chart options follow the declared type', () => {
  const ring = buildChartOption(seriesFixture('ring')) as {
    series: { type: string; radius: string[] }[];
  };
  expect(ring.series[0].type).toBe('pie');
  expect(ring.series[0].radius).toEqual(['40%', '70%']);
  const waterfall = buildChartOption(seriesFixture('waterfall')) as {
    series: { stack: string; data: unknown[] }[];
  };
  expect(waterfall.series).toHaveLength(2);
  expect(waterfall.series[0].stack).toBe('waterfall');
  const bars = buildChartOption(seriesFixture('bars')) as {
    xAxis: { type: string };
    yAxis: { type: string };
  };
  expect(bars.xAxis.type).toBe('value');
  expect(bars.yAxis.type).toBe('category');
  const line = buildChartOption(seriesFixture('line')) as {
    series: { type: string }[];
  };
  expect(line.series[0].type).toBe('line');
  const delta = buildChartOption(seriesFixture('delta')) as {
    series: { data: { value: number; itemStyle: { color: string } }[] }[];
  };
  expect(delta.series[0].data[1].itemStyle.color).toBe('#ff4d4f');
});

test('charts keep missing values empty instead of drawing zero', () => {
  const missing: ReportSeries = {
    ...seriesFixture('ring'),
    labels: ['A', 'B', 'C'],
    series: [{ name: '缺数', values: [null, 12, null] }],
  };
  const ring = buildChartOption(missing) as {
    series: { data: { name: string; value: number }[] }[];
  };
  expect(ring.series[0].data).toEqual([{ name: 'B', value: 12 }]);

  const waterfall = buildChartOption({
    ...missing,
    chartType: 'waterfall',
  }) as {
    series: { data: { value: number | null }[] }[];
  };
  expect(waterfall.series[1].data[0].value).toBeNull();
  expect(waterfall.series[1].data[2].value).toBeNull();
});

test('specialty chapter stacks pages and edits conclusions per page', () => {
  const commits: string[] = [];
  render(
    <ChapterSpecialty
      chapter={{
        code: '01',
        componentKey: 'sales-overview',
        title: '总体情况回顾',
        shortTitle: '总体情况回顾',
        status: 'VERIFIED',
        headline: '销售部结论',
        analysis: '分析',
        recommendation: '建议',
        facts: {
          kpis: [],
          ribbon: [],
          series: [],
          tables: [],
          issues: [],
          forecasts: [],
          cashWeeks: [],
          sources: ['月度数据版本 2026-10'],
          pages: [
            {
              pageKey: 'sales-overview',
              title: '核心指标看板与综合诊断',
              conclusion: '结论销售部：确认净收入 3031659.12 元。',
              facts: {
                kpis: [
                  {
                    code: 'REV',
                    label: '营业收入',
                    value: 303.17,
                    unit: '万元',
                    delta: -4.66,
                    deltaUnit: '万元',
                    status: 'COMPUTED',
                    reason: null,
                    formulaSnapshot: null,
                  },
                ],
                ribbon: [],
                series: [],
                tables: [
                  {
                    title: '核心指标与已登记目标',
                    columns: ['指标', '实际'],
                    rows: [['营业收入', '303.17']],
                    note: '',
                  },
                ],
                issues: [],
                forecasts: [],
                cashWeeks: [],
                sources: [],
              },
            },
          ],
        },
        error: null,
      }}
      headline="销售部结论"
      analysis="分析"
      recommendation="建议"
      editable
      onEdit={(field, next) => commits.push(field + ':' + next)}
      onDrill={() => {}}
    />,
  );
  expect(screen.getByText('核心指标看板与综合诊断')).toBeTruthy();
  expect(screen.getAllByText('营业收入').length).toBeGreaterThan(0);
  expect(screen.getByText('核心指标与已登记目标')).toBeTruthy();
  const boxes = screen.getAllByRole('textbox');
  fireEvent.input(boxes[1], { target: { textContent: '改后结论' } });
  fireEvent.blur(boxes[1]);
  expect(screen.getByText('改后结论')).toBeTruthy();
});

const viewText = (key: string, values: Record<string, string | number> = {}) => {
  const messages = require('@/locales/zh-CN').default as Record<string, string>;
  const id = `pages.reports.view.${key}`;
  return String(messages[id] ?? id).replace(/\{(\w+)\}/g, (_, name) =>
    String(values[name] ?? ''),
  );
};

const emptyFacts = (): ReportChapterFacts => ({
  kpis: [],
  ribbon: [],
  series: [],
  tables: [],
  issues: [],
  forecasts: [],
  cashWeeks: [],
  sources: ['月度数据版本 2026-10'],
  pages: [],
});

const chapterFixture = (
  componentKey: string,
  title: string,
  facts: ReportChapterFacts,
): ReportChapter => ({
  code: componentKey,
  componentKey,
  title,
  shortTitle: title,
  status: 'VERIFIED',
  headline: '',
  analysis: '',
  recommendation: '',
  facts,
  error: null,
});

const issueFixture = (
  ruleCode: string,
  name: string,
  objectKey: string,
  observed: number,
  unit: string,
  suggestion = '核实业务原因',
): ReportIssue => ({
  ruleCode,
  name,
  objectKey,
  observed,
  baseline: null,
  amount: observed,
  unit,
  owners: ['D01'],
  overlapGroup: 'TEST',
  explanation: `${name}口径说明`,
  suggestion,
});

test('legacy enterprise evidence snapshot groups clues and renders the prototype objects', () => {
  const facts = emptyFacts();
  const overdue = issueFixture('D06', '客户逾期应收', 'C001', 100, '元');
  const material = issueFixture('D04', '材料成本超标准', 'M0101', 10, '比例');
  facts.issues = [
    overdue,
    { ...overdue, observed: 200 },
    material,
    { ...material, observed: 20 },
    issueFixture('D01', '负贡献订单', 'SO202610013-01', -13942.46, '元', '复核报价审批及成本假设，测算同量调价方案'),
    issueFixture('D03', '首次合格率低于阈值', 'P003', 0.8851, '比例'),
    issueFixture('D05', '旧版物料待处置', '折价', 82500, '件'),
    issueFixture('D05', '旧版物料待处置', '捆绑销售', 37500, '件'),
    issueFixture('D07', '单位标准工时能耗上升', 'L01', 0.0082, '千瓦时/标准工时'),
    issueFixture('D07', '单位标准工时能耗上升', 'L03', 0.4452, '千瓦时/标准工时'),
    issueFixture('D08', '已完成订单延期（不限缺料）', 'SO202610021-01', 5, '自然日'),
    issueFixture('D08', '已完成订单延期（不限缺料）', 'SO202610022-01', 5, '自然日'),
    issueFixture('D08', '已完成订单延期（不限缺料）', 'SO202610023-01', 5, '自然日'),
  ];
  const overviewFacts = emptyFacts();
  overviewFacts.kpis = [
    {
      code: 'OP',
      label: '经营利润',
      value: 119.17,
      unit: '万元',
      delta: -5.76,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
  ];
  const normalized = normalizeEnterpriseEvidenceChapter(
    chapterFixture('dept-4', '问题证据与跨部门协同', facts),
    chapterFixture('dept-1', '经营总览', overviewFacts),
    viewText,
  );
  expect(normalized.headline).toBe('本月有 9 条线索待核实，涉及 7 类问题');
  expect(normalized.facts?.kpis.map((item) => item.code)).toEqual([
    'pending',
    'categories',
    'objects',
    'OP',
  ]);
  expect(normalized.facts?.kpis[0].value).toBe(9);
  expect(normalized.facts?.kpis[1].value).toBe(7);
  expect(normalized.facts?.kpis[2].value).toBe(9);
  expect(normalized.facts?.issues.find((item) => item.ruleCode === 'D06')?.observed).toBe(300);
  expect(normalized.facts?.issues.find((item) => item.ruleCode === 'D07')?.objectKey).toBe('L03');
  expect(normalized.facts?.series[0].labels).toEqual([
    '已完成订单延期（不限缺料）',
    '负贡献订单',
    '首次合格率低于阈值',
    '材料成本超标准',
    '旧版物料待处置',
    '客户逾期应收',
    '单位标准工时能耗上升',
  ]);

  render(
    <ChapterEvidenceEnterprise
      chapter={normalized}
      period="2026-10"
      headline={normalized.headline ?? ''}
      analysis={normalized.analysis ?? ''}
      recommendation={normalized.recommendation ?? ''}
      editable={false}
      onEdit={() => {}}
    />,
  );
  expect(screen.getByText('优先核查 SO202610013-01 的负贡献订单。线索尚待业务确认。')).toBeTruthy();
  expect(screen.getByText('线索分布')).toBeTruthy();
  expect(
    screen.getByText('SO202610021-01').parentElement?.textContent,
  ).toContain('5 自然日');
  expect(screen.queryByText('C001')).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: '核查对象' }));
  expect(screen.getByText('C001')).toBeTruthy();
  expect(screen.getByText('300')).toBeTruthy();
});

test('legacy enterprise measures snapshot renders forecast comparison and weekly cash balance', () => {
  const facts = emptyFacts();
  facts.forecasts = [
    {
      code: 'OP',
      label: '经营利润',
      unit: '元',
      current: 1191658.77,
      forecast: 1193527.92,
      lower: null,
      upper: null,
      method: '成本分项推演',
      targetPeriod: '2026-11',
      reliability: '短样本',
    },
    {
      code: 'OP_RATE',
      label: '经营利润率',
      unit: '%',
      current: 39.31,
      forecast: 39.33,
      lower: null,
      upper: null,
      method: '同口径利润率',
      targetPeriod: '2026-11',
      reliability: '短样本',
    },
  ];
  facts.cashWeeks = [
    { week: 1, inflow: 85.24, outflow: 90.8, balance: 3179.93 },
    { week: 2, inflow: 0, outflow: 11.31, balance: 3168.62 },
    { week: 3, inflow: 109.68, outflow: 0, balance: 3278.3 },
  ];
  facts.tables = [
    {
      title: '本月措施与承诺',
      columns: ['行动编码', '主责部门编码', '措施', '截止日期', '状态', '实际验证值'],
      rows: [['ACT01', 'D04', '催收重点客户', '2026-11-20', '进行中', '']],
      note: '',
    },
  ];
  const normalized = normalizeEnterpriseMeasuresChapter(
    chapterFixture('dept-5', '资金前瞻与经营措施', facts),
    viewText,
  );
  expect(normalized.headline).toBe('2026-11 预测 · 经营利润 119.35 万元');
  expect(normalized.facts?.kpis.map((item) => item.code)).toEqual([
    'OP',
    'OP_FORECAST',
    'OP_RATE',
    'OP_RATE_FORECAST',
  ]);
  render(
    <ChapterMeasuresEnterprise
      chapter={normalized}
      period="2026-10"
      headline={normalized.headline ?? ''}
      analysis={normalized.analysis ?? ''}
      recommendation={normalized.recommendation ?? ''}
      editable={false}
      onEdit={() => {}}
    />,
  );
  expect(screen.getByText('本月与下期对比')).toBeTruthy();
  expect(screen.getByText('增加 1,869.15 元')).toBeTruthy();
  expect(
    screen.getByText('本月 119.17 万元 · 增加 1,869.15 元'),
  ).toBeTruthy();
  expect(screen.getByText('最低余额 · 11-08')).toBeTruthy();
  expect(screen.getByText('3,168.62 万元')).toBeTruthy();
  const measures = screen.getByRole('button', { name: /措施与承诺/ });
  fireEvent.click(measures);
  expect(screen.getByText('催收重点客户')).toBeTruthy();
});

test('legacy enterprise follow-up snapshot renders progress matrix and current items', () => {
  const facts = emptyFacts();
  facts.kpis = [
    {
      code: 'items',
      label: '上月及更早事项',
      value: 1,
      unit: '项',
      delta: null,
      deltaUnit: null,
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'completed',
      label: '已登记实施完成',
      value: 0,
      unit: '项',
      delta: null,
      deltaUnit: null,
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'reviews',
      label: '已登记效果复核',
      value: 0,
      unit: '项',
      delta: null,
      deltaUnit: null,
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
  ];
  facts.tables = [
    {
      title: '上个月说要解决的问题做了没有',
      columns: ['事项编号', '责任人', '主线', '截止日', '完成状态', '实施与验收依据'],
      rows: [['SIM-1', 'E025', '稳收入', '2026-10-31', '模拟实施中', 'EV1']],
      note: '',
    },
    {
      title: '做完后指标有没有改善',
      columns: ['事项编号', '指标', '基准值', '目标', '本期值', '变化', '判断'],
      rows: [['SIM-1', '确认净收入', '300', '310', '305', '5', '观察中']],
      note: '',
    },
    {
      title: '没改善的原因有什么证据',
      columns: ['事项编号', '效果状态', '证据编号'],
      rows: [],
      note: '',
    },
    {
      title: '本月新增及持续事项索引',
      columns: ['事项编号', '主线', '责任人', '执行状态', '效果状态'],
      rows: [
        ['PDCA-1', '稳收入', 'E025', '进行中', '观察中'],
        ['PDCA-2', '控回款', 'E029', '进行中', '观察中'],
        ['PDCA-3', '保毛利', 'E033', '进行中', '观察中'],
      ],
      note: '',
    },
  ];
  const normalized = normalizeEnterpriseFollowupChapter(
    chapterFixture('dept-6', '上月改善事项与本月效果', facts),
    viewText,
  );
  expect(normalized.headline).toBe('上期 1 项措施进入本月复盘');
  expect(normalized.analysis).toBe('已登记完成 0 项，已登记效果复核 0 项。');
  expect(normalized.facts?.kpis[3].code).toBe('tracking');
  expect(normalized.facts?.kpis[3].value).toBe(3);
  const { container } = render(
    <ChapterFollowupEnterprise
      chapter={normalized}
      period="2026-10"
      headline={normalized.headline ?? ''}
      analysis={normalized.analysis ?? ''}
      recommendation={normalized.recommendation ?? ''}
      editable={false}
      onEdit={() => {}}
    />,
  );
  expect(screen.getByText('事项进展对照 · 项')).toBeTruthy();
  const tracking = container.querySelector('[data-insight-followup-row="tracking"]');
  expect(tracking?.textContent).toContain('本月跟踪事项3——');
  expect(screen.getByText('稳收入 · 确认净收入')).toBeTruthy();
  expect(screen.getByText('对照责任人、截止日和验收依据，记录措施实施前后的同口径指标。')).toBeTruthy();
});

test('sector contribution snapshot renders the prototype business board and normalized narrative', () => {
  const facts = emptyFacts();
  facts.kpis = [
    {
      code: 'sector-revenue',
      label: '确认净收入',
      value: 303.17,
      unit: '万元',
      delta: -4.66,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'sector-contribution',
      label: '订单贡献',
      value: 135.47,
      unit: '万元',
      delta: -5.76,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'sector-cash',
      label: '当月实际回款',
      value: 146.11,
      unit: '万元',
      delta: -21.18,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'sector-overdue',
      label: '月末逾期应收',
      value: 277.06,
      unit: '万元',
      delta: 139.28,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
  ];
  facts.ribbon = [
    { key: 'cumulative', value: 695.89, unit: '万元' },
    { key: 'max', value: 141.23, unit: '万元' },
    { key: 'min', value: 135.47, unit: '万元' },
    { key: 'vsFirst', value: -3.89, unit: '万元' },
  ];
  facts.series = [
    {
      title: '订单贡献 · 分月变化',
      unit: '万元',
      labels: ['6月', '7月', '8月', '9月', '10月'],
      series: [
        {
          name: '订单贡献',
          values: [139.36, 139.18, 140.67, 141.23, 135.47],
        },
      ],
      drillSheet: '订单贡献核算',
      chartType: 'line',
    },
    {
      title: '订单贡献',
      unit: '万元',
      labels: ['C001', 'C002', 'C003'],
      series: [{ name: '订单贡献', values: [71.03, 51.01, 13.42] }],
      drillSheet: '订单贡献核算',
      chartType: 'rank',
    },
  ];
  facts.tables = [
    {
      title: '订单贡献明细',
      columns: ['客户编码', '贡献_元'],
      rows: [['C001', '710314.01']],
      note: '',
    },
  ];
  const snapshotFacts = emptyFacts();
  snapshotFacts.kpis = facts.kpis;
  snapshotFacts.pages = [
    {
      pageKey: 'contribution',
      title: '订单贡献',
      conclusion: '订单贡献 135.47 万元，环比减少 5.76 万元',
      facts,
    },
  ];
  const chapter = chapterFixture('sector-contribution', '订单贡献', snapshotFacts);
  chapter.headline = '订单贡献 135.47 万元，环比减少 5.76 万元';
  chapter.analysis =
    '按维度查看构成与明细，合计与指标结果核对；跨月同口径比较，登记事项只读消费。';
  chapter.recommendation = chapter.analysis;
  const meta: ReportMeta = {
    id: 31,
    period: '2026-10',
    perspective: 'sector_sales',
    scope: 'SECTOR',
    status: 'COMPLETED',
    datasetVersionId: 7,
    templateName: '业务 · 销售',
    createdAt: '2026-10-31T08:00:00Z',
    createdByName: 'admin',
    jsonBody: JSON.stringify({
      period: '2026-10',
      perspective: 'sector_sales',
      perspectiveName: '业务 · 销售',
      chapters: [chapter],
    }),
  };

  const { container } = render(<ReportView meta={meta} token="token" />);
  const reportRoot = container.querySelector<HTMLElement>(
    '[data-insight-report-print-root]',
  );
  const reportScreen = reportRoot?.querySelector<HTMLElement>(
    '.ant-card-body > div',
  );
  expect(reportScreen).not.toBeNull();
  const view = within(reportScreen as HTMLElement);

  expect(
    view.getByText('订单贡献 135.47 万元，环比减少 5.76 万元'),
  ).toBeTruthy();
  const cards = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>('[data-code]') ?? [],
  );
  expect(cards.map((card) => card.dataset.code)).toEqual([
    'sector-contribution',
    'sector-revenue',
    'sector-cash',
    'sector-overdue',
  ]);
  expect(cards[0].dataset.sectorCurrent).toBe('true');
  expect(cards[0].dataset.tone).toBe('normal');
  expect(within(cards[0]).getByText('环比减少 5.76 万元')).toBeTruthy();
  expect(within(cards[3]).getByText('环比增加 139.28 万元')).toBeTruthy();

  expect(view.getByText('6–10 月对照')).toBeTruthy();
  expect(view.getByText('2026年6–10月累计')).toBeTruthy();
  expect(
    reportScreen?.querySelector('[data-band-key="cumulative"]')?.textContent,
  ).toContain('695.89万元');
  expect(view.getByText('减少 3.89 万元')).toBeTruthy();

  const ranking = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>('[data-sector-rank]') ?? [],
  );
  expect(ranking.map((row) => row.dataset.sectorRank)).toEqual([
    'C001',
    'C002',
    'C003',
  ]);
  expect(ranking[0].textContent).toContain('71.03万元');
  expect(
    view.getByRole('button', { name: '订单贡献 分月变化' }),
  ).toBeTruthy();
  expect(view.queryByText('订单贡献明细')).toBeNull();
  expect(view.queryByText(/规则命中/)).toBeNull();
  expect(
    view.getByText(
      'C001 为 71.03 万元，占本月合计的 52.43%。按订单净收入扣减销售成本及渠道履约费用。',
    ),
  ).toBeTruthy();
  expect(
    view.getByText(
      '逐单核对售价、直接成本与渠道履约费用，优先复查低贡献订单。',
    ),
  ).toBeTruthy();
});

test('sector review snapshot renders two-period comparisons and old-debt recovery analysis', () => {
  const facts = emptyFacts();
  facts.kpis = [
    {
      code: 'sector-revenue',
      label: '确认净收入',
      value: 303.17,
      unit: '万元',
      delta: -4.66,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'sector-contribution',
      label: '订单贡献',
      value: 135.47,
      unit: '万元',
      delta: -5.76,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'sector-cash',
      label: '当月实际回款',
      value: 146.11,
      unit: '万元',
      delta: -21.18,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
    {
      code: 'sector-overdue',
      label: '月末逾期应收',
      value: 277.06,
      unit: '万元',
      delta: 139.28,
      deltaUnit: '万元',
      status: 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    },
  ];
  facts.series = [
    {
      title: '上月逾期账款，本月收回多少',
      unit: '万元',
      labels: ['C001'],
      series: [{ name: '本月收回旧欠', values: [0] }],
      drillSheet: 'computed:overdue-recovery',
      chartType: 'columns',
    },
    ...[
      ['确认净收入', '307.82', '303.17', '订单贡献核算'],
      ['订单贡献', '141.23', '135.47', '订单贡献核算'],
      ['当月实际回款', '167.29', '146.11', '现金收支流水'],
      ['月末逾期应收', '137.78', '277.06', '月末应收账龄'],
    ].map(([label, previous, current, drillSheet]) => ({
      title: `${label}两期对照`,
      unit: '万元',
      labels: ['2026-09', '2026-10'],
      series: [
        {
          name: label,
          values: [Number(previous), Number(current)],
        },
      ],
      drillSheet,
      chartType: 'columns',
    })),
  ];
  facts.tables = [
    {
      title: '上月末账龄与本月到账逐笔匹配',
      columns: [
        '应收记录编码',
        '订单行编码',
        '上月末逾期_元',
        '本月匹配到账_元',
        '计入旧欠回收_元',
        '实际回款日',
      ],
      rows: [
        ['AR1', 'OL1', '224224', '0', '0', '本期无匹配到账'],
        ['AR2', 'OL2', '294294', '0', '0', '本期无匹配到账'],
        ['AR3', 'OL3', '252252', '0', '0', '本期无匹配到账'],
        ['AR4', 'OL4', '210210', '0', '0', '本期无匹配到账'],
        ['AR5', 'OL5', '105287', '0', '0', '本期无匹配到账'],
        ['AR6', 'OL6', '291564', '0', '0', '本期无匹配到账'],
      ],
      note: '',
    },
  ];
  const snapshotFacts = emptyFacts();
  snapshotFacts.pages = [
    {
      pageKey: 'review',
      title: '上期事项与本月实绩',
      conclusion: '结论同口径比较本月与上月。',
      facts,
    },
  ];
  const chapter = chapterFixture('sector-review', '跨月复盘', snapshotFacts);
  chapter.headline = '结论同口径比较本月与上月。';
  chapter.analysis = '按维度查看构成与明细，合计与指标结果核对。';
  chapter.recommendation = chapter.analysis;
  const meta: ReportMeta = {
    id: 32,
    period: '2026-10',
    perspective: 'sector_sales',
    scope: 'SECTOR',
    status: 'COMPLETED',
    datasetVersionId: 7,
    templateName: '业务 · 销售',
    createdAt: '2026-10-31T08:00:00Z',
    createdByName: 'admin',
    jsonBody: JSON.stringify({
      period: '2026-10',
      perspective: 'sector_sales',
      perspectiveName: '业务 · 销售',
      chapters: [chapter],
    }),
  };

  const { container } = render(<ReportView meta={meta} token="token" />);
  const reportRoot = container.querySelector<HTMLElement>(
    '[data-insight-report-print-root]',
  );
  const reportScreen = reportRoot?.querySelector<HTMLElement>(
    '.ant-card-body > div',
  );
  expect(reportScreen).not.toBeNull();
  const view = within(reportScreen as HTMLElement);

  expect(view.getByText('跨月复盘 · 4 项指标对照')).toBeTruthy();
  const cards = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>('[data-code]') ?? [],
  );
  expect(cards.map((card) => card.dataset.code)).toEqual([
    'sector-revenue',
    'sector-contribution',
    'sector-cash',
    'sector-overdue',
  ]);
  expect(cards[0].textContent).toContain('303.17万元');
  expect(cards[0].textContent).toContain('环比减少 4.66 万元');
  expect(cards[3].textContent).toContain('环比增加 139.28 万元');

  expect(view.getByText('上月 → 本月')).toBeTruthy();
  expect(view.getByText('环比变化')).toBeTruthy();
  const comparisons = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>(
      '[data-insight-review-compare]',
    ) ?? [],
  );
  expect(comparisons).toHaveLength(4);
  expect(comparisons[0].textContent).toContain('307.82万元→303.17万元');
  expect(comparisons[3].textContent).toContain('137.78万元→277.06万元');
  const changes = Array.from(
    reportScreen?.querySelectorAll<HTMLElement>('[data-insight-review-change]') ??
      [],
  );
  expect(changes[0].textContent).toContain('减少 4.66 万元');
  expect(changes[3].textContent).toContain('增加 139.28 万元');
  expect(
    view.getByText(
      '月末逾期 1,377,831 元，2026-10 到账中有 0 元可逐笔匹配这批旧欠。',
    ),
  ).toBeTruthy();
  expect(
    view.getByText('按客户核对签收、折让与退款，定位净收入变化的订单。'),
  ).toBeTruthy();
  expect(view.queryByText('上月末账龄与本月到账逐笔匹配')).toBeNull();
  expect(view.queryByText(/规则命中/)).toBeNull();
});

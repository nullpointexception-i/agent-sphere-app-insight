import {
  catalogFromPerspectives,
  type ReportCatalogData,
} from '@/constants/reportCatalog';
import type { ReportCatalogPerspective } from '@/services/reportCatalogApi';
import {
  applyConfigOps,
  canGenerate,
  checkedCount,
  clearSections,
  initialConfigState,
  parseConfigSentence,
  selectAllSections,
  selectObject,
  sectionsFor,
  setPeriod,
  toggleSection,
} from '@/components/reportConfig/reportConfigModel';

const chapter = (code: string, title: string, componentKey: string) => ({
  code,
  title,
  shortTitle: title,
  description: '',
  componentKey,
  metricCodes: [],
  params: {},
});

const GENERIC_TITLES = [
  '经营总览',
  '月末库存结构',
  '目标偏差与考核依据',
  '问题证据与跨部门协同',
  '本月措施与待决事项',
  '上月改善事项与本月效果',
];

function generic(code: string, name: string, enabled: boolean): ReportCatalogPerspective {
  return {
    code,
    name,
    scope: 'DEPT',
    enabled,
    chapters: GENERIC_TITLES.map((title, index) =>
      chapter(`0${index + 1}`, title, `dept-${index + 1}`),
    ),
  };
}

const PERSPECTIVES: ReportCatalogPerspective[] = [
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
  generic('dept_D02', '市场电商部', true),
  generic('dept_D09', '仓储物流部', true),
  generic('dept_D01', '销售部', false),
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
];

const MONTHS = ['2026-10', '2026-09'];
const CURRENT_MONTH = '2026-09';
const catalog: ReportCatalogData = catalogFromPerspectives(PERSPECTIVES, MONTHS);
const sample = '新增逾期应收，按客户列出前五名。把确认净收入改名为销售净收入。';

describe('catalog builder', () => {
  it('maps pack scopes to config cascades with names and enabled flags', () => {
    expect(catalog.objects.enterprise).toEqual(['dept_D00']);
    expect(catalog.objects.business).toEqual(['sector_sales']);
    expect(catalog.objects.department).toEqual([
      'dept_D02',
      'dept_D09',
      'dept_D01',
    ]);
    expect(catalog.names.dept_D09).toBe('仓储物流部');
    expect(catalog.enabled.dept_D01).toBe(false);
    expect(catalog.months).toEqual(MONTHS);
    expect(sectionsFor(catalog, 'enterprise', 'dept_D00')?.map((s) => s.componentKey))
      .toEqual(['dept-1', 'dept-2', 'dept-3', 'dept-4', 'dept-5', 'dept-6']);
    expect(sectionsFor(catalog, 'department', 'dept_D01')).toHaveLength(6);
  });
});

describe('config state transitions', () => {
  it('starts on enterprise with every section checked and the current month', () => {
    const state = initialConfigState(catalog, CURRENT_MONTH);
    expect(state.scope).toBe('enterprise');
    expect(state.objectKey).toBe('dept_D00');
    expect(state.period).toBe(CURRENT_MONTH);
    const sections = sectionsFor(catalog, state.scope, state.objectKey);
    expect(checkedCount(sections, state.checked)).toBe(6);
    expect(canGenerate(state, sections, catalog)).toBe(true);
  });

  it('falls back to the latest published month when the current month is unavailable', () => {
    const state = initialConfigState(catalog, '2026-11');
    expect(state.period).toBe('2026-10');
  });

  it('switching object restarts the checklist and drops top5/rename edits', () => {
    let state = initialConfigState(catalog, CURRENT_MONTH);
    state = applyConfigOps(state, [
      { type: 'top5', key: '02' },
      { type: 'rename', key: '01', name: '总览' },
    ]);
    state = selectObject(state, catalog, 'department', 'dept_D09');
    expect(state.top5).toEqual({});
    expect(state.renamed).toEqual({});
    expect(checkedCount(sectionsFor(catalog, 'department', 'dept_D09'), state.checked)).toBe(6);
  });

  it('clear disables generation; select all restores it; month and enabled gate', () => {
    let state = initialConfigState(catalog, CURRENT_MONTH);
    const sections = sectionsFor(catalog, state.scope, state.objectKey);
    state = clearSections(state);
    expect(canGenerate(state, sections, catalog)).toBe(false);
    state = selectAllSections(state, catalog);
    expect(canGenerate(state, sections, catalog)).toBe(true);
    state = toggleSection(state, '01', false);
    expect(checkedCount(sections, state.checked)).toBe(5);
    state = setPeriod(state, '2026-08');
    expect(canGenerate(state, sections, catalog)).toBe(false);
    state = setPeriod(state, '2026-10');
    const disabled = selectObject(state, catalog, 'department', 'dept_D01');
    expect(canGenerate(disabled, sectionsFor(catalog, 'department', 'dept_D01'), catalog)).toBe(false);
  });
});

describe('one-sentence parser', () => {
  const sections = sectionsFor(catalog, 'business', 'sector_sales');

  it('recognizes noop add, top five and rename by section title', () => {
    const state = selectObject(initialConfigState(catalog, CURRENT_MONTH), catalog, 'business', 'sector_sales');
    const ops = parseConfigSentence(sample, sections, state.checked);
    expect(ops).toEqual([
      { type: 'noop', key: 'overdue' },
      { type: 'top5', key: 'overdue' },
      { type: 'rename', key: 'revenue', name: '销售净收入' },
    ]);
  });

  it('proposes an add when the overdue section is unchecked', () => {
    const state = toggleSection(
      selectObject(initialConfigState(catalog, CURRENT_MONTH), catalog, 'business', 'sector_sales'),
      'overdue',
      false,
    );
    const ops = parseConfigSentence('新增逾期应收', sections, state.checked);
    expect(ops).toEqual([{ type: 'add', key: 'overdue' }]);
  });

  it('ignores rules whose section is absent from the current list', () => {
    const deptSections = sectionsFor(catalog, 'department', 'dept_D09');
    expect(parseConfigSentence(sample, deptSections, {})).toEqual([]);
    expect(parseConfigSentence(sample, undefined, {})).toEqual([]);
  });

  it('returns nothing for unmatched text', () => {
    expect(parseConfigSentence('随便写点什么', sections, {})).toEqual([]);
  });

  it('apply mutates a copy only; cancel keeps state untouched', () => {
    const state = toggleSection(
      selectObject(initialConfigState(catalog, CURRENT_MONTH), catalog, 'business', 'sector_sales'),
      'overdue',
      false,
    );
    const ops = parseConfigSentence(sample, sections, state.checked);
    const next = applyConfigOps(state, ops);
    expect(next.checked.overdue).toBe(true);
    expect(next.top5.overdue).toBe(true);
    expect(next.renamed.revenue).toBe('销售净收入');
    expect(state.checked.overdue).toBe(false);
    expect(state.top5).toEqual({});
    expect(state.renamed).toEqual({});
  });
});

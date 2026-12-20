export const REPORT_HISTORY_ID = 'insight-report-history';

export interface PageMeta {
  key: string;
  path: string;
  titleKey: string;
  descKey: string;
  guideKey: string;
  group: 'main' | 'more' | 'context' | 'top' | 'hidden';
}

export const PAGES: PageMeta[] = [
  {
    key: 'home',
    path: '/',
    titleKey: 'menu.home',
    descKey: 'pages.overview.description',
    guideKey: 'guide.ask.text',
    group: 'hidden',
  },
  {
    key: 'profit',
    path: '/profit',
    titleKey: 'menu.profit',
    descKey: 'pages.profit.description',
    guideKey: 'guide.ask.text',
    group: 'context',
  },
  {
    key: 'worklist',
    path: '/worklist',
    titleKey: 'menu.worklist',
    descKey: 'pages.worklist.description',
    guideKey: 'guide.ask.text',
    group: 'context',
  },
  {
    key: 'opportunities',
    path: '/opportunities',
    titleKey: 'menu.opportunities',
    descKey: 'pages.opportunities.description',
    guideKey: 'guide.ask.text',
    group: 'context',
  },
  {
    key: 'ask',
    path: '/ask',
    titleKey: 'menu.ask',
    descKey: 'pages.ask.description',
    guideKey: 'guide.ask.text',
    group: 'main',
  },
  {
    key: 'metrics',
    path: '/metrics',
    titleKey: 'menu.metrics',
    descKey: 'pages.metrics.description',
    guideKey: 'guide.metrics.text',
    group: 'main',
  },
  {
    key: 'reports',
    path: '/reports',
    titleKey: 'menu.reports',
    descKey: 'pages.reports.description',
    guideKey: 'guide.reports.text',
    group: 'main',
  },
  {
    key: 'knowledge',
    path: '/knowledge',
    titleKey: 'menu.knowledge',
    descKey: 'pages.knowledge.description',
    guideKey: 'guide.knowledge.text',
    group: 'main',
  },
  {
    key: 'trusted',
    path: '/trusted',
    titleKey: 'menu.trusted',
    descKey: 'pages.trusted.description',
    guideKey: 'guide.trusted.text',
    group: 'more',
  },
  {
    key: 'findings',
    path: '/findings',
    titleKey: 'menu.findings',
    descKey: 'pages.findings.description',
    guideKey: 'guide.findings.text',
    group: 'more',
  },
  {
    key: 'scenarios',
    path: '/scenarios',
    titleKey: 'menu.scenarios',
    descKey: 'pages.scenarios.description',
    guideKey: 'guide.scenarios.text',
    group: 'more',
  },
  {
    key: 'skills',
    path: '/skills',
    titleKey: 'menu.skills',
    descKey: 'pages.skills.description',
    guideKey: 'guide.skills.text',
    group: 'more',
  },
  {
    key: 'readiness',
    path: '/readiness',
    titleKey: 'menu.readiness',
    descKey: 'pages.readiness.description',
    guideKey: 'guide.readiness.text',
    group: 'more',
  },
  {
    key: 'datasources',
    path: '/datasources',
    titleKey: 'menu.datasources',
    descKey: 'pages.datasources.description',
    guideKey: 'guide.datasources.text',
    group: 'more',
  },
  {
    key: 'model',
    path: '/model',
    titleKey: 'menu.model',
    descKey: 'pages.model.description',
    guideKey: 'guide.model.text',
    group: 'more',
  },
  {
    key: 'deepseek',
    path: '/deepseek',
    titleKey: 'menu.deepseek',
    descKey: 'pages.deepseek.description',
    guideKey: 'guide.ask.text',
    group: 'more',
  },
  {
    key: 'actions',
    path: '/actions',
    titleKey: 'menu.actions',
    descKey: 'pages.actions.description',
    guideKey: 'guide.actions.text',
    group: 'top',
  },
  {
    key: 'analysis',
    path: '/analysis',
    titleKey: 'menu.analysis',
    descKey: 'pages.analysis.description',
    guideKey: 'guide.analysis.text',
    group: 'hidden',
  },
  {
    key: 'proposals',
    path: '/proposals',
    titleKey: 'menu.proposals',
    descKey: 'pages.proposals.description',
    guideKey: 'guide.proposals.text',
    group: 'context',
  },
  {
    key: 'plans',
    path: '/plans',
    titleKey: 'menu.plans',
    descKey: 'pages.plans.description',
    guideKey: 'guide.plans.text',
    group: 'context',
  },
  {
    key: 'reviews',
    path: '/reviews',
    titleKey: 'menu.reviews',
    descKey: 'pages.reviews.description',
    guideKey: 'guide.reviews.text',
    group: 'hidden',
  },
  {
    key: 'trace',
    path: '/trace',
    titleKey: 'menu.trace',
    descKey: 'pages.trace.description',
    guideKey: 'guide.trace.text',
    group: 'hidden',
  },
  {
    key: 'deliveries',
    path: '/deliveries',
    titleKey: 'menu.deliveries',
    descKey: 'pages.deliveries.description',
    guideKey: 'guide.deliveries.text',
    group: 'hidden',
  },
  {
    key: 'budgets',
    path: '/budgets',
    titleKey: 'menu.budgets',
    descKey: 'pages.budgets.description',
    guideKey: 'guide.budgets.text',
    group: 'hidden',
  },
  {
    key: 'cashflow',
    path: '/cashflow',
    titleKey: 'menu.cashflow',
    descKey: 'pages.cashflow.description',
    guideKey: 'guide.cashflow.text',
    group: 'hidden',
  },
  {
    key: 'strategy',
    path: '/strategy',
    titleKey: 'menu.strategy',
    descKey: 'pages.strategy.description',
    guideKey: 'guide.strategy.text',
    group: 'hidden',
  },
  {
    key: 'department',
    path: '/department',
    titleKey: 'menu.department',
    descKey: 'pages.department.description',
    guideKey: 'guide.department.text',
    group: 'hidden',
  },
];

export function findPage(pathname: string): PageMeta {
  const normalized = pathname.replace(/\/+$/, '') || '/';
  return (
    PAGES.find((page) => page.path === normalized) ??
    PAGES.find(
      (page) => page.path !== '/' && normalized.startsWith(`${page.path}/`),
    ) ??
    PAGES[0]
  );
}

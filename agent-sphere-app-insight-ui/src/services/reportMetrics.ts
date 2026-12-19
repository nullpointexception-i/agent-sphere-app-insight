import type { ReportPerspective } from './insight';

type PerspectiveCode = ReportPerspective['code'];

const SECTION_BY_METRIC: Record<
  string,
  Partial<Record<PerspectiveCode, string[]>>
> = {
  SALES_REVENUE: {
    ENTERPRISE: ['OPERATIONS_OVERVIEW', 'PROFIT_BREAKDOWN'],
    SALES: ['REVENUE_AND_BUDGET'],
  },
  DIRECT_COST: {
    ENTERPRISE: ['PROFIT_BREAKDOWN'],
    MANUFACTURING: ['COST_OVERVIEW', 'COST_COMPONENTS', 'COST_AND_MARGIN'],
  },
  GROSS_MARGIN: {
    ENTERPRISE: ['OPERATIONS_OVERVIEW'],
    MANUFACTURING: ['COST_AND_MARGIN'],
  },
  VARIABLE_COST: { ENTERPRISE: ['PROFIT_BREAKDOWN'] },
  EXPENSE_RATE: { ENTERPRISE: ['OPERATIONS_OVERVIEW'] },
  OPERATING_PROFIT: {
    ENTERPRISE: ['OPERATIONS_OVERVIEW', 'PROFIT_BREAKDOWN'],
  },
  AOV: { SALES: ['ORDER_VALUE'] },
  REFUND_RATE: {
    ENTERPRISE: ['ORDERS_AND_USERS'],
    SALES: ['REFUNDS_AND_REPURCHASE'],
  },
  REPURCHASE_RATE: {
    ENTERPRISE: ['ORDERS_AND_USERS'],
    SALES: ['REFUNDS_AND_REPURCHASE'],
  },
  INVENTORY_TURNOVER_DAYS: {
    ENTERPRISE: ['INVENTORY_AND_FULFILLMENT'],
    MANUFACTURING: ['INVENTORY_AND_PICKING'],
  },
  PICKING_ACCURACY: {
    ENTERPRISE: ['INVENTORY_AND_FULFILLMENT'],
    MANUFACTURING: ['INVENTORY_AND_PICKING'],
  },
  SKU_AVG_CONTRIBUTION: {
    ENTERPRISE: ['ORDERS_AND_USERS'],
    SALES: ['PRODUCT_CONTRIBUTION'],
  },
  SALES_REVENUE_ATTAINMENT: {
    ENTERPRISE: ['BUDGET_ATTAINMENT'],
    SALES: ['REVENUE_AND_BUDGET'],
  },
  OPERATING_PROFIT_ATTAINMENT: { ENTERPRISE: ['BUDGET_ATTAINMENT'] },
};

export function reportPerspectivesForMetric(
  metricCode: string,
): PerspectiveCode[] {
  return Object.entries(SECTION_BY_METRIC)
    .filter(([code]) => code === metricCode)
    .flatMap(([, sections]) => Object.keys(sections) as PerspectiveCode[]);
}

export function reportSectionsForMetric(
  metricCode: string,
  perspective: PerspectiveCode,
): string[] {
  return SECTION_BY_METRIC[metricCode]?.[perspective] ?? [];
}

export function reportMetricCatalog() {
  return SECTION_BY_METRIC;
}

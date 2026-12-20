import { readCostRankings } from '@/services/costRanking';
import { readExpenseRankings } from '@/services/expenseRanking';
import { readSalesRankings } from '@/services/salesRanking';

const PERIOD = '2026-10';

const salesRule = { dimension: 'product_code', metricCode: 'SALES_REVENUE', limit: 5 };
const salesGroup = {
  key: 'P1',
  status: 'COMPUTED',
  grossGmv: 100,
  refundAmount: 10,
  value: 90,
  rowCount: 2,
};
const costRule = { dimension: 'product_code', metricCode: 'DIRECT_COST', limit: 20 };
const costGroup = {
  key: 'P1',
  materialCost: 30,
  laborCost: 20,
  manufacturingOverhead: 10,
  value: 60,
  rowCount: 2,
  status: 'COMPUTED',
};
const expenseRule = { dimension: 'expense_category', metricCode: 'VARIABLE_COST', limit: 6 };
const expenseGroup = { key: 'travel', value: 60, rowCount: 2, status: 'COMPUTED' };

function salesSnapshot(overrides: Record<string, unknown> = {}) {
  return JSON.stringify({
    period: PERIOD,
    perspective: 'SALES',
    metrics: [{ code: 'AOV', datasetVersionId: 7, basis: { sourceVersionIds: { sales: 3 } } }],
    salesRankings: [{ rule: salesRule, salesVersionId: 3, groups: [salesGroup] }],
    ...overrides,
  });
}

function costSnapshot(overrides: Record<string, unknown> = {}) {
  return JSON.stringify({
    period: PERIOD,
    metrics: [{ code: 'DIRECT_COST', datasetVersionId: 7, basis: { sourceVersionIds: { cost: 4 } } }],
    costRankings: [{ rule: costRule, costVersionId: 4, groups: [costGroup] }],
    ...overrides,
  });
}

function expenseSnapshot(overrides: Record<string, unknown> = {}) {
  return JSON.stringify({
    period: PERIOD,
    metrics: [{ code: 'VARIABLE_COST', datasetVersionId: 7, basis: { sourceVersionIds: { expense: 5 } } }],
    expenseRankings: [{ rule: expenseRule, expenseVersionId: 5, groups: [expenseGroup] }],
    ...overrides,
  });
}

describe('frozen ranking snapshot readers', () => {
  it('reads valid sales, cost and expense snapshots', () => {
    expect(readSalesRankings(salesSnapshot(), PERIOD)).toEqual({
      release: 7,
      sales: 3,
      rankings: [{ rule: salesRule, salesVersionId: 3, groups: [salesGroup] }],
    });
    expect(readCostRankings(costSnapshot(), PERIOD)).toEqual({
      release: 7,
      source: 4,
      rankings: [{ rule: costRule, costVersionId: 4, groups: [costGroup] }],
    });
    expect(readExpenseRankings(expenseSnapshot(), PERIOD)).toEqual({
      release: 7,
      source: 5,
      rankings: [{ rule: expenseRule, expenseVersionId: 5, groups: [expenseGroup] }],
    });
  });

  it('returns undefined without a body or without frozen rankings', () => {
    for (const read of [readSalesRankings, readCostRankings, readExpenseRankings]) {
      expect(read(undefined, PERIOD)).toBeUndefined();
      expect(read('{}', PERIOD)).toBeUndefined();
    }
  });

  it('rejects period mismatch, broken JSON and foreign source versions', () => {
    expect(readSalesRankings(salesSnapshot(), '2026-09')).toBeNull();
    expect(readCostRankings(costSnapshot(), '2026-09')).toBeNull();
    expect(readExpenseRankings(expenseSnapshot(), '2026-09')).toBeNull();
    expect(readSalesRankings('{oops', PERIOD)).toBeNull();
    expect(readCostRankings('{oops', PERIOD)).toBeNull();
    expect(readExpenseRankings('{oops', PERIOD)).toBeNull();
    expect(
      readCostRankings(
        costSnapshot({
          costRankings: [{ rule: costRule, costVersionId: 99, groups: [costGroup] }],
        }),
        PERIOD,
      ),
    ).toBeNull();
  });

  it('keeps the sales-only perspective and source fallback rules', () => {
    expect(readSalesRankings(salesSnapshot({ perspective: 'ENTERPRISE' }), PERIOD)).toBeNull();
    // Sales may fall back to the release id when no explicit sales source is pinned.
    const fallback = salesSnapshot({
      metrics: [{ code: 'AOV', datasetVersionId: 7, basis: {} }],
      salesRankings: [{ rule: salesRule, salesVersionId: 7, groups: [salesGroup] }],
    });
    expect(readSalesRankings(fallback, PERIOD)).toMatchObject({ release: 7, sales: 7 });
    // Cost has no fallback: a missing cost source is invalid.
    const missingSource = costSnapshot({
      metrics: [{ code: 'DIRECT_COST', datasetVersionId: 7, basis: {} }],
    });
    expect(readCostRankings(missingSource, PERIOD)).toBeNull();
  });

  it('rejects groups beyond the rule limit or with inconsistent values', () => {
    expect(
      readCostRankings(
        costSnapshot({
          costRankings: [
            { rule: { ...costRule, limit: 1 }, costVersionId: 4, groups: [costGroup, costGroup] },
          ],
        }),
        PERIOD,
      ),
    ).toBeNull();
    expect(
      readExpenseRankings(
        expenseSnapshot({
          expenseRankings: [
            {
              rule: expenseRule,
              expenseVersionId: 5,
              groups: [{ ...expenseGroup, status: 'NOT_CALCULABLE', value: 5 }],
            },
          ],
        }),
        PERIOD,
      ),
    ).toBeNull();
    expect(
      readSalesRankings(
        salesSnapshot({
          salesRankings: [
            {
              rule: salesRule,
              salesVersionId: 3,
              groups: [{ ...salesGroup, status: 'NOT_CALCULABLE', value: null, grossGmv: 10 }],
            },
          ],
        }),
        PERIOD,
      ),
    ).toBeNull();
  });
});

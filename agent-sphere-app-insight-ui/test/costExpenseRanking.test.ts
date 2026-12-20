import {
  sameCostRules,
  validCostRules,
} from '@/services/costRanking';
import {
  sameExpenseRules,
  validExpenseRules,
} from '@/services/expenseRanking';

describe('cost and expense ranking contracts', () => {
  it('accepts the supported product and expense-account rules', () => {
    const cost = [{ dimension: 'product_code', metricCode: 'DIRECT_COST', limit: 5 }] as const;
    const expense = [{ dimension: 'expense_category', metricCode: 'VARIABLE_COST', limit: 6 }] as const;
    expect(validCostRules(cost)).toBe(true);
    expect(validExpenseRules(expense)).toBe(true);
    expect(sameCostRules(cost, [...cost])).toBe(true);
    expect(sameExpenseRules(expense, [...expense])).toBe(true);
  });

  it('rejects unsupported dimensions, duplicate rules and out-of-range limits', () => {
    expect(validCostRules([{ dimension: 'sales_channel', metricCode: 'DIRECT_COST', limit: 5 }])).toBe(false);
    expect(validExpenseRules([{ dimension: 'product_code', metricCode: 'VARIABLE_COST', limit: 6 }])).toBe(false);
    expect(
      validCostRules([
        { dimension: 'product_code', metricCode: 'DIRECT_COST', limit: 5 },
        { dimension: 'product_code', metricCode: 'DIRECT_COST', limit: 3 },
      ]),
    ).toBe(false);
    expect(validExpenseRules([{ dimension: 'expense_category', metricCode: 'VARIABLE_COST', limit: 21 }])).toBe(false);
  });
});

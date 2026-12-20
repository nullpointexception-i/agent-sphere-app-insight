jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    formatMessage: ({ id }, values = {}) =>
      require('@/locales/zh-CN').default[id].replace(/\{(\w+)\}/g, (_, key) =>
        String(values[key]),
      ),
  }),
}));

import { renderToStaticMarkup } from 'react-dom/server';
import { createElement } from 'react';
import { SalesReconciliation, SalesFields } from '@/components/WorkbookReview';

it('explains the disputed amount and shows editable field, unit and source choices', () => {
  const review = {
    fileName: 'sales.xlsx',
    sheets: [
      {
        name: 'Records',
        headers: ['订单号', '净GMV（含税）', '退款金额'],
        columns: [],
      },
    ],
    sales: {
      sheetNames: ['Notes', 'Records'],
      mapping: {
        sheet: 'Records',
        headerRow: 4,
        columns: { order_no: 1, refund_amount: 3 },
        units: { refund_amount: 'FEN' },
        layout: 'l',
      },
      issues: [{ code: 'AMBIGUOUS_AMOUNT', field: 'gross_gmv' }],
    },
  };
  const markup = renderToStaticMarkup(
    createElement(SalesFields, {
      review,
      onChange: jest.fn(),
      onEditing: jest.fn(),
    }),
  );
  for (const expected of [
    'Records',
    '表头行',
    '订单号',
    '业务日期',
    '用户',
    '商品',
    '渠道',
    '含税 GMV',
    '退款金额',
    '分',
    '不能使用净额',
  ]) {
    expect(markup).toContain(expected);
  }
});

it('reviews the original product, three cost fields, units and converted amounts without sales copy', () => {
  const markup = renderToStaticMarkup(
    createElement(SalesFields, {
      review: {
        sheets: [{ name: 'Ledger', headers: ['A','B','C','D'], columns: [] }],
        sales: {
          sheetNames: ['Ledger'], issues: [],
          mapping: {
            tableType: 'cost', sheet: 'Ledger', headerRow: 3,
            columns: { product_code: 1, material_cost: 2, labor_cost: 3, manufacturing_overhead: 4 },
            units: { material_cost: 'WAN_CNY', labor_cost: 'FEN', manufacturing_overhead: 'CNY' },
          },
        },
        costSummary: { period: '2026-11', rowCount: 7, materialCost: 700, laborCost: 140, manufacturingOverhead: 35, sourceRows: [4,5,6,7,8,9,10] },
      },
      onChange: jest.fn(), onEditing: jest.fn(),
    }),
  );
  for (const label of ['产品编码','材料成本','人工成本','制造费用','万元','分','2026-11','700','140','35','4–10']) {
    expect(markup).toContain(label);
  }
  expect(markup).not.toContain('支付订单');
});

it('shows the sales month, totals, sheet and original row gaps, not sequential order numbers', () => {
  const markup = renderToStaticMarkup(
    createElement(SalesReconciliation, {
      sheet: 'Records',
      summary: {
        period: '2026-11',
        rowCount: 4,
        sourceRows: [5, 6, 7, 11],
        grossGmv: 113.25,
        refundAmount: 13.25,
      },
    }),
  );
  for (const expected of [
    'Records',
    '2026-11',
    '4 行',
    '113.25',
    '13.25',
    '5–7',
    '11',
  ]) {
    expect(markup).toContain(expected);
  }
});

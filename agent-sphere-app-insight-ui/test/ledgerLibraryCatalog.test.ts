import {
  departmentLabelKey,
  LIBRARY_CATEGORIES,
  LIBRARY_DEPARTMENTS,
} from '@/components/ledger/ledgerCatalog';

const fs = require('node:fs');
const path = require('node:path');

function localeText(fileName: string): string {
  return fs.readFileSync(
    path.join(__dirname, '..', 'src', 'locales', fileName),
    'utf8',
  );
}

describe('metric library filter catalogs', () => {
  it('lists the full authorized department roster D00-D12 in demo order', () => {
    expect(LIBRARY_DEPARTMENTS).toEqual([
      'D00', 'D01', 'D02', 'D03', 'D04', 'D05', 'D06',
      'D07', 'D08', 'D09', 'D10', 'D11', 'D12',
    ]);
  });

  it('lists the eight topics plus 信息化 in demo order', () => {
    expect(LIBRARY_CATEGORIES).toEqual([
      '销售与订单', '盈利与成本', '生产与效率', '采购与供应', '质量管理',
      '库存与交付', '资金与回款', '研发与创新', '信息化',
    ]);
  });

  it('builds a department label key per code', () => {
    expect(departmentLabelKey('D01')).toBe('pages.metrics.library.dept.D01');
  });

  it('translates every department and the all-options in both locales', () => {
    const zh = localeText('zh-CN.ts');
    const en = localeText('en-US.ts');
    for (const code of LIBRARY_DEPARTMENTS) {
      const key = departmentLabelKey(code);
      expect(zh).toContain(`'${key}':`);
      expect(en).toContain(`'${key}':`);
    }
    for (const key of [
      'pages.metrics.library.departmentAll',
      'pages.metrics.library.categoryAll',
    ]) {
      expect(zh).toContain(`'${key}':`);
      expect(en).toContain(`'${key}':`);
    }
  });
});

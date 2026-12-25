/**
 * Fixed filter catalogs for the metric library, aligned with the approved
 * operations demo. The department list is the full authorized responsibility
 * department roster (D00-D12); a metric belongs to exactly one responsibility
 * department, so selecting a department that owns no metric (for example the
 * D00 executive perspective) yields an empty list. The category list is the
 * eight analysis topics plus 信息化. Both are display attributes: they filter
 * the library list only and never change metric definitions or enterprise totals.
 * The catalogs stay complete regardless of the active filters.
 */
export const LIBRARY_DEPARTMENTS = [
  'D00',
  'D01',
  'D02',
  'D03',
  'D04',
  'D05',
  'D06',
  'D07',
  'D08',
  'D09',
  'D10',
  'D11',
  'D12',
] as const;

export const LIBRARY_CATEGORIES = [
  '销售与订单',
  '盈利与成本',
  '生产与效率',
  '采购与供应',
  '质量管理',
  '库存与交付',
  '资金与回款',
  '研发与创新',
  '信息化',
] as const;

/** i18n key for a responsibility department display name. */
export function departmentLabelKey(code: string): string {
  return `pages.metrics.library.dept.${code}`;
}

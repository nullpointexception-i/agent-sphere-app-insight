import {
  type CostDimension,
  type CostRanking,
  sameCostRules,
  validCostRules,
} from './costRanking';
import {
  type ExpenseDimension,
  type ExpenseRanking,
  sameExpenseRules,
  validExpenseRules,
} from './expenseRanking';
import type { ReportOutlineRequest, ReportPerspective } from './insight';
import {
  type SalesDimension,
  type SalesRanking,
  sameRules,
  validRules,
} from './salesRanking';

export interface OutlineDraft {
  sections: string[];
  sectionTitles: Record<string, string>;
  salesRankings: SalesRanking[];
  costRankings?: CostRanking[];
  expenseRankings?: ExpenseRanking[];
}

export interface SuggestionRequest
  extends Pick<
    ReportOutlineRequest,
    'period' | 'datasetVersionId' | 'perspective'
  > {
  templateId?: number;
  templateVersion?: number;
  instruction: string;
  current: OutlineDraft;
}

export interface OutlinePreview
  extends Omit<SuggestionRequest, 'instruction' | 'current'> {
  before: OutlineDraft;
  after: OutlineDraft;
}

const TITLE_LIMIT = 120;

function validDraft(
  draft: OutlineDraft,
  view: ReportPerspective,
  fields?: readonly string[] | null,
) {
  const titles = draft?.sectionTitles;
  const sales = draft?.salesRankings ?? [];
  const costs = draft?.costRankings ?? [];
  const expenses = draft?.expenseRankings ?? [];
  const supportedFields = fields ?? [];
  return (
    Array.isArray(draft?.sections) &&
    new Set(draft.sections).size === draft.sections.length &&
    draft.sections.every((code) => view.sections.includes(code)) &&
    titles &&
    typeof titles === 'object' &&
    !Array.isArray(titles) &&
    Object.entries(titles).every(
      ([code, title]) =>
        draft.sections.includes(code) &&
        typeof title === 'string' &&
        title.trim() &&
        title.length <= TITLE_LIMIT,
    ) &&
    validRules(sales) &&
    sales.every(
      (rule) =>
        view.code === 'SALES' && supportedFields.includes(rule.dimension),
    ) &&
    validCostRules(costs) &&
    costs.every(
      (rule) =>
        view.code !== 'SALES' && supportedFields.includes(rule.dimension),
    ) &&
    validExpenseRules(expenses) &&
    expenses.every(
      (rule) =>
        view.code !== 'SALES' && supportedFields.includes(rule.dimension),
    )
  );
}

function sameDraft(a: OutlineDraft, b: OutlineDraft) {
  return (
    a.sections.length === b.sections.length &&
    a.sections.every(
      (code, index) =>
        code === b.sections[index] &&
        a.sectionTitles[code] === b.sectionTitles[code],
    ) &&
    sameRules(a.salesRankings, b.salesRankings) &&
    sameCostRules(a.costRankings ?? [], b.costRankings ?? []) &&
    sameExpenseRules(a.expenseRankings ?? [], b.expenseRankings ?? [])
  );
}

export function validatePreview(
  preview: OutlinePreview,
  request: SuggestionRequest,
  view: ReportPerspective,
  fields?: (SalesDimension | CostDimension | ExpenseDimension)[] | null,
) {
  if (
    preview?.period !== request.period ||
    preview.datasetVersionId !== request.datasetVersionId ||
    preview.perspective !== request.perspective ||
    (preview.templateId ?? undefined) !== request.templateId ||
    (preview.templateVersion ?? undefined) !== request.templateVersion ||
    !validDraft(preview.before, view, fields) ||
    !sameDraft(preview.before, request.current) ||
    !validDraft(preview.after, view, fields) ||
    !preview.after.sections.length ||
    sameDraft(preview.before, preview.after)
  )
    throw new Error('Invalid outline suggestion');
  return preview;
}

import { useLayoutEffect, useRef, useState } from 'react';
import type { CostDimension } from '@/services/costRanking';
import type { ExpenseDimension } from '@/services/expenseRanking';
import {
  confirmReportOutline,
  type ReportPerspective,
  type ReportTemplateItem,
  suggestReportOutline,
} from '@/services/insight';
import type {
  OutlineDraft,
  OutlinePreview,
} from '@/services/outlineSuggestion';
import type { SalesDimension } from '@/services/salesRanking';
import { useShell } from '@/shell/context';

export interface AssistantProps extends OutlineDraft {
  view: ReportPerspective;
  period: string;
  datasetVersionId: number;
  template?: ReportTemplateItem;
  fields?: (SalesDimension | CostDimension | ExpenseDimension)[] | null;
  onApply: (draft: OutlineDraft) => void;
}

function failure(error: unknown) {
  const e = error as {
    response?: { status?: number; data?: { message?: string } };
    data?: { message?: string };
  };
  if (e?.response?.status === 401 || e?.response?.status === 403)
    return 'denied';
  if (e?.response?.status === 400) return 'outdated';
  switch (e?.response?.data?.message ?? e?.data?.message) {
    case 'AS_NOT_CONFIGURED':
      return 'notConfigured';
    case 'AS_TIMEOUT':
      return 'timeout';
    case 'AS_EMPTY_BODY':
    case 'AS_INVALID_BODY':
      return 'unsupported';
    default:
      return 'failed';
  }
}

export function useOutlineSuggestion({
  view,
  period,
  datasetVersionId,
  template,
  sections,
  sectionTitles,
  salesRankings,
  costRankings = [],
  expenseRankings = [],
  fields,
  onApply,
}: AssistantProps) {
  const token = useShell().getToken();
  const [instruction, setInstruction] = useState('');
  const [preview, setPreview] = useState<OutlinePreview>();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string>();
  const revision = useRef(0);

  function cancel() {
    revision.current++;
    setPending(false);
    setPreview(undefined);
    setError(undefined);
  }

  // A different draft invalidates even an in-flight apply, including an edit followed by undo.
  useLayoutEffect(() => {
    cancel();
    return () => {
      revision.current++;
    };
  }, [
    token,
    view,
    period,
    datasetVersionId,
    template,
    sections,
    sectionTitles,
    salesRankings,
    costRankings,
    expenseRankings,
    fields,
  ]);

  const canSuggest =
    !!token &&
    !pending &&
    !!instruction.trim() &&
    (view.code === 'SALES'
      ? fields !== undefined &&
        salesRankings.every((rule) =>
          fields?.some((field) => field === rule.dimension),
        )
      : fields !== undefined &&
        costRankings.every((rule) =>
          fields?.some((field) => field === rule.dimension),
        ) &&
        expenseRankings.every((rule) =>
          fields?.some((field) => field === rule.dimension),
        ));
  async function suggest() {
    if (!canSuggest) return;
    cancel();
    const id = revision.current;
    setPending(true);
    try {
      const titles = Object.fromEntries(
        Object.entries(sectionTitles)
          .filter(([, value]) => value.trim())
          .map(([code, value]) => [code, value.trim()]),
      );
      const result = await suggestReportOutline(
        token,
        {
          period,
          datasetVersionId,
          perspective: view.code,
          templateId: template?.id,
          templateVersion: template?.version,
          current: {
            sections,
            sectionTitles: titles,
            salesRankings,
            ...(costRankings.length ? { costRankings } : {}),
            ...(expenseRankings.length ? { expenseRankings } : {}),
          },
          instruction: instruction.trim(),
        },
        view,
        fields,
      );
      if (id === revision.current) setPreview(result);
    } catch (e) {
      if (id === revision.current) setError(failure(e));
    } finally {
      if (id === revision.current) setPending(false);
    }
  }

  async function apply() {
    if (!preview || pending) return;
    const id = ++revision.current;
    const { after } = preview;
    setPending(true);
    try {
      // Recheck current permission, release and ranking availability; this does not confirm the user's final outline.
      await confirmReportOutline(token, {
        period,
        datasetVersionId,
        perspective: view.code,
        sections: after.sections,
        salesRankings: after.salesRankings,
        costRankings: after.costRankings ?? [],
        expenseRankings: after.expenseRankings ?? [],
      });
      if (id !== revision.current) return;
      cancel();
      setInstruction('');
      onApply(after);
    } catch (e) {
      if (id !== revision.current) return;
      cancel();
      setError(failure(e));
    }
  }

  return {
    instruction,
    edit: (next: string) => {
      cancel();
      setInstruction(next);
    },
    preview,
    pending,
    error,
    canSuggest,
    suggest,
    apply,
    cancel,
  };
}

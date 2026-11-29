import type { ChatTimelineRow } from '@/services/chat';

export const INTERNAL_TOOL_NAMES = new Set(['builtin_12', 'builtin_7']);

export function displayState(row: ChatTimelineRow): string {
  return String(row.content?.state ?? row.state ?? 'RUNNING');
}

export function isInternalTool(row: ChatTimelineRow): boolean {
  if (row.kind !== 'tool') return false;
  const content = row.content ?? {};
  return (
    INTERNAL_TOOL_NAMES.has(String(content.toolName ?? '')) ||
    content.displayName === 'Finish' ||
    content.displayName === 'Ask Clarification'
  );
}

export function formatDuration(ms?: number | null): string {
  if (ms == null || !Number.isFinite(ms) || ms < 0) return '';
  if (ms < 1000) return '<1s';
  const seconds = Math.round(ms / 1000);
  if (seconds < 60) return `${seconds}s`;
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  return rest ? `${minutes}m${rest}s` : `${minutes}m`;
}

export function prettyJson(value?: unknown): string {
  if (value == null || value === '') return '';
  if (typeof value === 'string') {
    try {
      return JSON.stringify(JSON.parse(value), null, 2);
    } catch {
      return value;
    }
  }
  try {
    return JSON.stringify(value, null, 2);
  } catch {
    return String(value);
  }
}

export function toolResultText(value?: unknown): string {
  if (value == null || value === '') return '';
  if (typeof value !== 'string') {
    if (Array.isArray((value as any)?.content)) {
      const text = (value as any).content
        .map((item: any) => (typeof item?.text === 'string' ? item.text : ''))
        .filter(Boolean)
        .join('\n');
      return text || prettyJson(value);
    }
    return prettyJson(value);
  }
  try {
    const parsed = JSON.parse(value);
    if (Array.isArray(parsed?.content)) {
      const text = parsed.content
        .map((item: any) => (typeof item?.text === 'string' ? item.text : ''))
        .filter(Boolean)
        .join('\n');
      return text || prettyJson(value);
    }
    return JSON.stringify(parsed, null, 2);
  } catch {
    return value;
  }
}

/** Extracts the finish tool's final summary when the backend did not persist an assistant reply. */
export function finishSummary(row: ChatTimelineRow): string {
  if (row.kind !== 'tool') return '';
  const content = row.content ?? {};
  const name = String(content.toolName ?? '');
  const display = String(content.displayName ?? '');
  if (name !== 'builtin_12' && display !== 'Finish') return '';
  for (const raw of [content.args, content.artifact, content.argumentsJson]) {
    if (!raw) continue;
    if (typeof raw === 'object') {
      const summary = (raw as any)?.summary;
      if (typeof summary === 'string' && summary.trim()) return summary.trim();
      continue;
    }
    try {
      const parsed = JSON.parse(String(raw));
      if (typeof parsed?.summary === 'string' && parsed.summary.trim()) {
        return parsed.summary.trim();
      }
    } catch {
      // Ignore malformed finish payloads.
    }
  }
  return '';
}

/**
 * Older/partial backend snapshots may keep the final answer only in the finish tool
 * payload. Surface it as an assistant row instead of silently hiding the tool.
 */
export function withFinishFallback(rows: ChatTimelineRow[]): ChatTimelineRow[] {
  const replyByRun = new Set<number>();
  const summaryByRun = new Map<number, { seq: number; text: string }>();
  for (const row of rows) {
    const runId = Number(row.runId);
    if (!Number.isFinite(runId)) continue;
    if (row.kind === 'assistant' && String(row.content?.reply ?? '').trim()) {
      replyByRun.add(runId);
    }
    if (row.kind === 'tool') {
      const text = finishSummary(row);
      if (text) {
        const previous = summaryByRun.get(runId);
        if (!previous || previous.seq < row.seq) {
          summaryByRun.set(runId, { seq: row.seq, text });
        }
      }
    }
  }
  if (!summaryByRun.size) return rows;
  const synthetic: ChatTimelineRow[] = [];
  for (const [runId, value] of summaryByRun) {
    if (replyByRun.has(runId)) continue;
    synthetic.push({
      seq: value.seq + 0.1,
      runId,
      kind: 'assistant',
      state: 'COMPLETED',
      content: { reply: value.text, fallbackFromFinish: true },
    });
  }
  if (!synthetic.length) return rows;
  return [...rows, ...synthetic].sort((a, b) => a.seq - b.seq);
}

function mergeContent(
  existing: Record<string, any> | null | undefined,
  incoming: Record<string, any> | null | undefined,
) {
  const content = { ...(existing ?? {}), ...(incoming ?? {}) };
  const preserved = [
    'reply',
    'thinking',
    'text',
    'description',
    'response',
    'options',
    'type',
    'clarificationId',
  ];
  for (const field of preserved) {
    if (!content[field] && existing?.[field]) {
      content[field] = existing[field];
    }
  }
  return content;
}

/** Merges authoritative timeline rows by seq and removes optimistic local user rows. */
export function mergeTimelineRows(
  previous: ChatTimelineRow[],
  incoming: ChatTimelineRow[],
): ChatTimelineRow[] {
  if (!incoming.length) return previous;
  const incomingUserText = new Set(
    incoming
      .filter((row) => row.kind === 'user')
      .map((row) => String(row.content?.text ?? '').trim())
      .filter(Boolean),
  );
  const incomingClarifications = new Set(
    incoming
      .filter((row) => row.kind === 'clarification')
      .map((row) => String(row.content?.clarificationId ?? '').trim())
      .filter(Boolean),
  );
  const map = new Map<number, ChatTimelineRow>();
  for (const row of previous) {
    if (
      row.seq < 0 &&
      row.kind === 'user' &&
      incomingUserText.has(String(row.content?.text ?? '').trim())
    ) {
      continue;
    }
    // Streamed clarification events have no timeline seq; once the authoritative
    // row arrives, drop the optimistic duplicate with the same clarificationId.
    if (
      row.seq < 0 &&
      row.kind === 'clarification' &&
      incomingClarifications.has(
        String(row.content?.clarificationId ?? '').trim(),
      )
    ) {
      continue;
    }
    map.set(row.seq, row);
  }
  for (const row of incoming) {
    if (!Number.isFinite(row.seq)) continue;
    const existing = map.get(row.seq);
    map.set(row.seq, {
      ...(existing ?? {}),
      ...row,
      content: mergeContent(existing?.content, row.content),
    });
  }
  return [...map.values()].sort((a, b) => a.seq - b.seq);
}

/**
 * Updates a clarification in place when streamed events arrive without a seq.
 * Keeps the authoritative seq and never downgrades an answered row back to pending.
 */
export function mergeClarificationRow(
  previous: ChatTimelineRow[],
  incoming: ChatTimelineRow,
): ChatTimelineRow[] {
  const clarificationId = String(
    incoming.content?.clarificationId ?? '',
  ).trim();
  if (!clarificationId) return mergeTimelineRows(previous, [incoming]);
  const index = previous.findIndex(
    (row) =>
      row.kind === 'clarification' &&
      String(row.content?.clarificationId ?? '').trim() === clarificationId,
  );
  if (index < 0) return mergeTimelineRows(previous, [incoming]);
  const existing = previous[index];
  const answered =
    displayState(existing).toUpperCase() === 'ANSWERED' &&
    String(incoming.state ?? '').toUpperCase() === 'PENDING';
  const next = previous.slice();
  next[index] = {
    ...existing,
    ...incoming,
    seq: existing.seq,
    state: answered ? existing.state : (incoming.state ?? existing.state),
    content: mergeContent(existing.content, incoming.content),
  };
  return next;
}

/** Appends streamed tokens to an assistant row, creating it when necessary. */ export function appendAssistantDelta(
  previous: ChatTimelineRow[],
  input: {
    seq?: number;
    runId?: number;
    field: 'reply' | 'thinking';
    text: string;
  },
): ChatTimelineRow[] {
  if (!input.text) return previous;
  const seq = input.seq ?? -Date.now();
  const existing = previous.find((row) => row.seq === seq);
  if (existing) {
    return previous.map((row) =>
      row.seq === seq
        ? {
            ...row,
            state: row.state ?? 'RUNNING',
            content: {
              ...(row.content ?? {}),
              [input.field]:
                String(row.content?.[input.field] ?? '') + input.text,
            },
          }
        : row,
    );
  }
  return [
    ...previous,
    {
      seq,
      runId: input.runId,
      kind: 'assistant',
      state: 'RUNNING',
      content: {
        [input.field]: input.text,
      },
    },
  ].sort((a, b) => a.seq - b.seq);
}

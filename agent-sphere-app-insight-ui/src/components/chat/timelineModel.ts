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

export function prettyJson(value?: string | null): string {
  if (!value) return '';
  try {
    return JSON.stringify(JSON.parse(value), null, 2);
  } catch {
    return value;
  }
}

export function toolResultText(value?: string | null): string {
  if (!value) return '';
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

function mergeContent(
  existing: Record<string, any> | null | undefined,
  incoming: Record<string, any> | null | undefined,
) {
  const content = { ...(existing ?? {}), ...(incoming ?? {}) };
  for (const field of ['reply', 'thinking', 'text']) {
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
  const map = new Map<number, ChatTimelineRow>();
  for (const row of previous) {
    if (
      row.seq < 0 &&
      row.kind === 'user' &&
      incomingUserText.has(String(row.content?.text ?? '').trim())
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

/** Appends streamed tokens to an assistant row, creating it when necessary. */
export function appendAssistantDelta(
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

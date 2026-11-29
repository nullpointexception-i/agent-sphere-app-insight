import type { ChatTimelineRow } from './chat';

export type ChatRunStatus =
  | 'running'
  | 'completed'
  | 'failed'
  | 'cancelled'
  | 'waiting'
  | 'awaiting';

export type NormalizedChatEvent =
  | {
      type: 'content' | 'thinking';
      runId?: number;
      seq?: number;
      text: string;
      firstFrame?: boolean;
    }
  | {
      type: 'tool_preparing';
      runId?: number;
      publishId?: string;
      name?: string;
    }
  | {
      type: 'tool';
      runId?: number;
      publishId?: string;
      toolName?: string;
      displayName?: string;
      argumentsJson?: string;
      artifact?: string;
      status: 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'FAILED';
      subtype: string;
    }
  | {
      type: 'run';
      runId?: number;
      status: ChatRunStatus;
      subtype: string;
      title?: string;
    }
  | { type: 'run_status'; row: ChatTimelineRow }
  | { type: 'clarification'; row: ChatTimelineRow }
  | {
      type: 'compaction';
      status: ChatRunStatus;
      text?: string;
      title?: string;
      seq?: number;
    }
  | { type: 'ignored' };

const TOOL_STATUS: Record<
  string,
  'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'FAILED'
> = {
  tool_call_started: 'PENDING',
  tool_call_in_progress: 'RUNNING',
  tool_call_succeeded: 'SUCCEEDED',
  tool_call_failed: 'FAILED',
};

const RUN_STATUS: Record<string, ChatRunStatus> = {
  run_pending: 'running',
  run_running: 'running',
  run_completed: 'completed',
  run_failed: 'failed',
  run_cancelled: 'cancelled',
  run_waiting: 'waiting',
  run_awaiting_user: 'awaiting',
};

function numberValue(value: unknown): number | undefined {
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined;
}

function stringValue(value: unknown): string | undefined {
  return typeof value === 'string' && value ? value : undefined;
}

/** Converts one AS runtime SSE envelope into a small renderable event. */
export function normalizeChatEvent(payload: unknown): NormalizedChatEvent {
  if (!payload || typeof payload !== 'object') {
    return { type: 'ignored' };
  }
  const envelope = payload as Record<string, any>;
  const data =
    envelope.data && typeof envelope.data === 'object'
      ? envelope.data
      : envelope;
  const eventType = String(envelope.eventType ?? envelope.type ?? '');
  const runId = numberValue(data.runId ?? envelope.runId);
  const seq = numberValue(data.seq ?? envelope.seq);
  const subType = String(data.reasoningSubType ?? data.status ?? '');

  if (eventType === 'content_token') {
    return {
      type: 'content',
      runId,
      seq,
      text: stringValue(data.response) ?? '',
    };
  }

  if (eventType === 'reasoning_token') {
    if (subType === 'model_reason') {
      return {
        type: 'thinking',
        runId,
        seq,
        text: stringValue(data.response) ?? '',
        firstFrame: Boolean(data.firstFrame),
      };
    }
    if (subType === 'tool_input_preparing') {
      return {
        type: 'tool_preparing',
        runId,
        publishId: stringValue(data.publishId),
        name:
          stringValue(data.displayNameCn) ||
          stringValue(data.displayNameEn) ||
          stringValue(data.toolName),
      };
    }
    if (TOOL_STATUS[subType]) {
      return {
        type: 'tool',
        runId,
        publishId: stringValue(data.publishId),
        toolName: stringValue(data.toolName),
        displayName:
          stringValue(data.displayNameCn) ||
          stringValue(data.displayNameEn) ||
          stringValue(data.toolName),
        argumentsJson: stringValue(data.argumentsJson),
        artifact: stringValue(data.artifact),
        status: TOOL_STATUS[subType],
        subtype: subType,
      };
    }
    if (RUN_STATUS[subType]) {
      return {
        type: 'run',
        runId,
        status: RUN_STATUS[subType],
        subtype: subType,
        title:
          stringValue(data.statusTitle) || stringValue(data.assistantReply),
      };
    }
    if (subType.startsWith('compaction_')) {
      return {
        type: 'compaction',
        status:
          subType === 'compaction_completed'
            ? 'completed'
            : subType === 'compaction_failed'
              ? 'failed'
              : 'running',
        text: stringValue(data.response),
        title: stringValue(data.statusTitle),
        seq,
      };
    }
  }

  if (eventType === 'run_status' || data.kind === 'run_status') {
    const state = String(data.status ?? data.state ?? 'RUNNING');
    return {
      type: 'run_status',
      row: {
        seq: seq ?? -Date.now(),
        runId,
        kind: 'run_status',
        state,
        subtype: stringValue(data.waitKind) || state,
        title:
          stringValue(data.statusTitle) || stringValue(data.assistantReply),
        content: {
          text:
            stringValue(data.statusTitle) ||
            stringValue(data.assistantReply) ||
            '',
          state,
          modelName: data.modelName,
          durationMs: data.durationMs,
          usage: data.usage,
        },
      },
    };
  }

  if (eventType.startsWith('clarification_')) {
    const question =
      stringValue(data.question) || stringValue(data.prompt) || '';
    const answered =
      eventType === 'clarification_responded' ||
      eventType === 'clarification_answered';
    const cancelled =
      eventType === 'clarification_dismissed' ||
      eventType === 'clarification_cancelled';
    const state = cancelled ? 'CANCELLED' : answered ? 'ANSWERED' : 'PENDING';
    return {
      type: 'clarification',
      row: {
        seq: seq ?? -Date.now(),
        runId,
        kind: 'clarification',
        state,
        title: stringValue(data.statusTitle),
        content: {
          title: stringValue(data.statusTitle),
          description: question,
          text: question,
          response: answered ? stringValue(data.response) : null,
          type: stringValue(data.type) || 'input',
          options: data.options,
          multiple: data.multiple,
          clarificationId: data.clarificationId,
          state,
        },
      },
    };
  }

  return { type: 'ignored' };
}

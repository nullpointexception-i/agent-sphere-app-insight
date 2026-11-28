import { request } from '@umijs/max';

/** AS application APIs are served from the same origin as the shell. */
const AS_BASE = '/api/v1';

export interface ChatSessionVO {
  sessionId: number;
}

export interface ChatSendVO {
  runId?: number;
  status?: string;
  queueId?: string;
}

export function createChatSession(token: string, sceneId: number) {
  return request<ChatSessionVO>(
    `${AS_BASE}/application/apps/scenes/${sceneId}/chat-session`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function sendChatMessage(
  token: string,
  sessionId: number,
  message: string,
) {
  return request<ChatSendVO>(`${AS_BASE}/runtime/${sessionId}/chat`, {
    method: 'POST',
    data: { message },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

/** Recognises the terminal run status frame so the caller can stop waiting for more tokens. */
function isTerminal(payload: unknown): boolean {
  if (!payload || typeof payload !== 'object') {
    return false;
  }
  const record = payload as Record<string, unknown>;
  const data =
    record.data && typeof record.data === 'object'
      ? (record.data as Record<string, unknown>)
      : record;
  const subType = data.reasoningSubType ?? record.reasoningSubType;
  return (
    subType === 'run_completed' ||
    subType === 'run_failed' ||
    subType === 'run_cancelled'
  );
}

function extractText(payload: unknown): string {
  if (!payload || typeof payload !== 'object') {
    return '';
  }
  const record = payload as Record<string, unknown>;
  const eventType = record.eventType;
  const data =
    record.data && typeof record.data === 'object'
      ? (record.data as Record<string, unknown>)
      : record;
  // AS streams reasoning tokens and the final answer in the same shape; only
  // render content tokens, otherwise the chat shows the model's thinking.
  if (typeof eventType === 'string') {
    if (eventType !== 'content_token') {
      return '';
    }
    return typeof data.response === 'string' ? data.response : '';
  }
  for (const key of ['delta', 'content', 'text', 'message', 'response']) {
    const value = data[key];
    if (typeof value === 'string' && value) {
      return value;
    }
  }
  return '';
}

/** Reads the AS session SSE stream and forwards text deltas to the caller. */
export async function streamSession(
  token: string,
  sessionId: number,
  onText: (text: string) => void,
  signal: AbortSignal,
) {
  const response = await fetch(`${AS_BASE}/runtime/${sessionId}/stream`, {
    headers: { Authorization: `Bearer ${token}` },
    signal,
  });
  if (!response.ok || !response.body) {
    throw new Error(`stream failed: ${response.status}`);
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  while (true) {
    const { done, value } = await reader.read();
    if (done) {
      break;
    }
    buffer += decoder.decode(value, { stream: true });
    const events = buffer.split('\n\n');
    buffer = events.pop() ?? '';
    for (const event of events) {
      const dataLines = event
        .split('\n')
        .filter((line) => line.startsWith('data:'))
        .map((line) => line.slice(5).trim());
      if (!dataLines.length) {
        continue;
      }
      const raw = dataLines.join('\n');
      if (raw === '[DONE]') {
        return;
      }
      if (raw === 'ping' || raw === 'pong' || raw.startsWith(':')) {
        // AS sends plain-text heartbeats on long-lived streams.
        continue;
      }
      try {
        const payload = JSON.parse(raw);
        if (isTerminal(payload)) {
          return;
        }
        const text = extractText(payload);
        if (text) {
          onText(text);
        }
      } catch {
        // Ignore malformed keepalive frames instead of showing them as answers.
      }
    }
  }
}

import { request } from '@umijs/max';
import { asApiBase } from '@/shell/runtimeConfig';

/** AS application APIs are served from the same origin as the shell. */

export interface ChatSessionVO {
  sessionId: number;
}

/** Session summary returned by the scene session list (`GET /application/apps/scenes/{id}/sessions`). */
export interface ChatSessionSummary {
  id: number;
  title?: string | null;
  summary?: string | null;
  sceneId?: number | null;
  agentInstanceId?: number | null;
  agentInstanceName?: string | null;
  sessionType?: string | null;
  status?: string | null;
  createdBy?: string | null;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface ChatSessionPage {
  records: ChatSessionSummary[];
  total: number;
  page: number;
  pageSize: number;
}

/** Scene-scoped history for the current user, paginated by the API. */
export function listChatSessions(
  token: string,
  sceneId: number,
  params: { page?: number; pageSize?: number; keyword?: string } = {},
) {
  return request<ChatSessionPage>(
    `${asApiBase()}/application/apps/scenes/${sceneId}/sessions`,
    {
      method: 'GET',
      params: {
        page: params.page ?? 1,
        pageSize: params.pageSize ?? 50,
        keyword: params.keyword,
      },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export interface ChatSendVO {
  runId?: number;
  status?: string;
  queueId?: string;
}

export interface ChatTimelineRow {
  seq: number;
  runId?: number | null;
  kind: string;
  subtype?: string | null;
  state?: string | null;
  title?: string | null;
  content?: Record<string, any> | null;
  refRunId?: number | null;
  refInteractionId?: number | null;
  refToolCallId?: number | null;
}

export interface ChatTimelinePage {
  rows: ChatTimelineRow[];
  hasMore?: boolean;
  oldestSeq?: number | null;
  newestSeq?: number | null;
}

export interface ChatRuntimeState {
  blockReasons?: string[];
  [key: string]: unknown;
}

export function createChatSession(token: string, sceneId: number) {
  return request<ChatSessionVO>(
    `${asApiBase()}/application/apps/scenes/${sceneId}/chat-session`,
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
  return request<ChatSendVO>(`${asApiBase()}/runtime/${sessionId}/chat`, {
    method: 'POST',
    data: { message },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getChatTimeline(
  token: string,
  sessionId: number,
  params: { beforeSeq?: number; afterSeq?: number; limit?: number } = {},
) {
  return request<ChatTimelinePage>(
    `${asApiBase()}/instance/sessions/${sessionId}/timeline`,
    {
      method: 'GET',
      params: { limit: params.limit ?? 30, ...params },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getChatRuntimeState(token: string, sessionId: number) {
  return request<ChatRuntimeState>(
    `${asApiBase()}/instance/sessions/${sessionId}/state`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

/** Answers one clarification card and resumes the parked run. */
export function clarifyRun(
  token: string,
  sessionId: number,
  runId: number,
  response: string,
  clarificationId?: string,
) {
  return request<unknown>(
    `${asApiBase()}/runtime/${sessionId}/run/${runId}/clarify`,
    {
      method: 'POST',
      data: { response, clarificationId },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export interface ChatStreamCallbacks {
  onOpen?: () => void;
  onMessage?: (payload: unknown) => void;
  onError?: (error: Error) => void;
}

const SSE_CONNECT_TIMEOUT_MS = 20_000;
const SSE_WATCHDOG_MS = 65_000;

/**
 * Keeps one long-lived SSE connection per AS session. Unlike the previous
 * per-message stream helper, this never resolves when a run completes; the
 * session stream stays open for later turns and reconnects at the page level.
 */
export async function connectChatStream(
  token: string,
  sessionId: number,
  callbacks: ChatStreamCallbacks,
  signal: AbortSignal,
) {
  const controller = new AbortController();
  const abortFromExternal = () => controller.abort();
  if (signal.aborted) return;
  signal.addEventListener('abort', abortFromExternal, { once: true });
  let timedOut = false;
  const connectTimer = window.setTimeout(() => {
    timedOut = true;
    controller.abort();
  }, SSE_CONNECT_TIMEOUT_MS);

  try {
    const response = await fetch(`${asApiBase()}/runtime/${sessionId}/stream`, {
      cache: 'no-store',
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: 'text/event-stream',
        'Cache-Control': 'no-cache',
      },
      signal: controller.signal,
    });
    if (!response.ok || !response.body) {
      callbacks.onError?.(new Error(`stream failed: ${response.status}`));
      return;
    }
    window.clearTimeout(connectTimer);
    callbacks.onOpen?.();

    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    let lastDataAt = Date.now();
    const watchdog = window.setInterval(() => {
      if (Date.now() - lastDataAt > SSE_WATCHDOG_MS) {
        window.clearInterval(watchdog);
        callbacks.onError?.(new Error('SSE timeout'));
        void reader.cancel();
      }
    }, 10_000);

    try {
      while (true) {
        const { done, value } = await reader.read();
        if (done) {
          if (!signal.aborted) {
            callbacks.onError?.(new Error('SSE stream ended'));
          }
          return;
        }
        lastDataAt = Date.now();
        buffer += decoder.decode(value, { stream: true });
        const frames = buffer.split('\n\n');
        buffer = frames.pop() ?? '';
        for (const frame of frames) {
          const trimmed = frame.trim();
          if (!trimmed || trimmed.startsWith(':')) {
            continue;
          }
          const dataLines = trimmed
            .split('\n')
            .filter((line) => line.startsWith('data:'))
            .map((line) => line.slice(5).trim());
          if (!dataLines.length) {
            continue;
          }
          const raw = dataLines.join('\n');
          if (raw === '[DONE]' || raw === 'ping' || raw === 'pong') {
            continue;
          }
          try {
            callbacks.onMessage?.(JSON.parse(raw));
          } catch {
            // Ignore malformed heartbeats; SSE bodies are JSON envelopes.
          }
        }
      }
    } finally {
      window.clearInterval(watchdog);
    }
  } catch (error: unknown) {
    if (timedOut) {
      callbacks.onError?.(new Error('SSE connect timeout'));
      return;
    }
    if (error instanceof DOMException && error.name === 'AbortError') {
      return;
    }
    callbacks.onError?.(
      error instanceof Error ? error : new Error('SSE failed'),
    );
  } finally {
    window.clearTimeout(connectTimer);
    signal.removeEventListener('abort', abortFromExternal);
  }
}

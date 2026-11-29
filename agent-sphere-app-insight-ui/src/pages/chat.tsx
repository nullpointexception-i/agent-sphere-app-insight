import {
  ArrowUpOutlined,
  AudioOutlined,
  PaperClipOutlined,
  PictureOutlined,
  RightOutlined,
  RobotOutlined,
} from '@ant-design/icons';
import { useIntl, useLocation, useNavigate } from '@umijs/max';
import {
  Alert,
  Button,
  Drawer,
  Input,
  List,
  Space,
  Spin,
  Tag,
  Tooltip,
  Typography,
} from 'antd';
import { useEffect, useRef, useState } from 'react';
import { ChatTimeline } from '@/components/chat/ChatTimeline';
import {
  appendAssistantDelta,
  finishSummary,
  mergeClarificationRow,
  mergeTimelineRows,
} from '@/components/chat/timelineModel';
import {
  type ChatRuntimeState,
  type ChatSessionSummary,
  type ChatTimelinePage,
  type ChatTimelineRow,
  clarifyRun,
  connectChatStream,
  createChatSession,
  getChatRuntimeState,
  getChatTimeline,
  listChatSessions,
  sendChatMessage,
} from '@/services/chat';
import { normalizeChatEvent } from '@/services/chatEvents';
import {
  type AnalysisItem,
  createAnalysis,
  getAnalyses,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const SCENE_KEY = 'insight.chatSceneId';
const DATASET_VERSION_KEY = 'insight.datasetVersionId';
const SESSION_KEY_PREFIX = 'insight.chatSession.';
const PRIMARY = '#1677ff';
const SUGGESTIONS = [
  'pages.chat.suggestion.profit',
  'pages.chat.suggestion.business',
  'pages.chat.suggestion.focus',
  'pages.chat.suggestion.discount',
  'pages.chat.suggestion.order',
  'pages.chat.suggestion.cash',
];
const RUNNING = 'RUNNING';
const COMPLETED = 'COMPLETED';
/** Distance in px from the bottom that still counts as "following the reply". */
const AUTO_SCROLL_THRESHOLD = 48;
/** How long a wheel/touch gesture marks subsequent scrolls as user-driven. */
const USER_SCROLL_INTENT_MS = 600;
const SESSION_LIST_LIMIT = 50;

function sceneOfSession(contextData?: string | null): number | null {
  if (!contextData) return null;
  try {
    const parsed = JSON.parse(contextData);
    const value = Number(parsed?.sceneId);
    return Number.isFinite(value) && value > 0 ? value : null;
  } catch {
    return null;
  }
}

export default function ChatPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const location = useLocation();
  const shell = useShell();
  const token = shell.getToken();
  const user = shell.getUser();
  const configuredScene = String(shell.appConfig?.sceneId ?? '').trim();
  const [sceneId, setSceneId] = useState(
    localStorage.getItem(SCENE_KEY) ?? configuredScene,
  );
  const [sessionId, setSessionId] = useState<number | null>(null);
  const [timeline, setTimeline] = useState<ChatTimelineRow[]>([]);
  const [hasMore, setHasMore] = useState(false);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [preparingTool, setPreparingTool] = useState<{ name?: string } | null>(
    null,
  );
  const [draft, setDraft] = useState('');
  const [recentOpen, setRecentOpen] = useState(false);
  const [recent, setRecent] = useState<AnalysisItem[]>([]);
  const [recentLoading, setRecentLoading] = useState(false);
  const [sessionsOpen, setSessionsOpen] = useState(false);
  const [sessions, setSessions] = useState<ChatSessionSummary[]>([]);
  const [sessionsLoading, setSessionsLoading] = useState(false);
  const handledSessionsTokenRef = useRef<string | null>(null);
  const timelineRef = useRef<ChatTimelineRow[]>([]);
  const scrollRef = useRef<HTMLDivElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);
  const stickToBottomRef = useRef(true);
  const userScrollIntentRef = useRef(false);
  const userScrollTimerRef = useRef<number | null>(null);
  const sessionRef = useRef<number | null>(null);
  const activeRunRef = useRef<number | null>(null);
  const pendingQuestionRef = useRef('');
  const savedRunsRef = useRef<Set<number>>(new Set());
  const newestSeqRef = useRef<number | null>(null);
  const oldestSeqRef = useRef<number | null>(null);
  const localSeqRef = useRef(-1);
  const sseAbortRef = useRef<AbortController | null>(null);
  const sseClosedRef = useRef(false);
  const reconnectTimerRef = useRef<number | null>(null);
  const reconnectAttemptRef = useRef(0);
  const requestEpochRef = useRef(0);
  const toolRefreshTimerRef = useRef<number | null>(null);
  const handlePayloadRef = useRef<(payload: unknown) => void>(() => {});
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const datasetVersionId = Number(
    localStorage.getItem(DATASET_VERSION_KEY) ?? 0,
  );
  const hasConversation = timeline.length > 0;
  const hasPendingClarification = timeline.some(
    (row) =>
      row.kind === 'clarification' &&
      String(row.content?.state ?? row.state ?? '').toUpperCase() === 'PENDING',
  );
  const sessionKey = `${SESSION_KEY_PREFIX}${sceneId}.${user.id ?? 0}`;

  // The chat scene is part of the application config; the host passes it via
  // appConfig. Cache it so collected sessions stay addressable offline.
  useEffect(() => {
    if (configuredScene && sceneId !== configuredScene) {
      setSceneId(configuredScene);
    }
    if (sceneId) {
      localStorage.setItem(SCENE_KEY, sceneId);
    }
  }, [configuredScene, sceneId]);

  const handleScroll = () => {
    const el = scrollRef.current;
    if (!el) return;
    const gap = el.scrollHeight - el.scrollTop - el.clientHeight;
    if (gap < AUTO_SCROLL_THRESHOLD) {
      stickToBottomRef.current = true;
      return;
    }
    // Browser scroll anchoring also fires scroll events; only an explicit user
    // gesture may opt the viewport out of following the reply.
    if (userScrollIntentRef.current) {
      stickToBottomRef.current = false;
    }
  };

  const markUserScrollIntent = () => {
    userScrollIntentRef.current = true;
    if (userScrollTimerRef.current != null) {
      window.clearTimeout(userScrollTimerRef.current);
    }
    userScrollTimerRef.current = window.setTimeout(() => {
      userScrollIntentRef.current = false;
      userScrollTimerRef.current = null;
    }, USER_SCROLL_INTENT_MS);
  };

  // Follow new thinking/reply content only while the user is parked at the
  // bottom; scrolling up means they are reading history and must not be pulled.
  useEffect(() => {
    if (!stickToBottomRef.current) return;
    const el = scrollRef.current;
    if (!el) return;
    const frame = window.requestAnimationFrame(() => {
      el.scrollTop = el.scrollHeight;
    });
    return () => window.cancelAnimationFrame(frame);
  }, [timeline]);

  // Streamed markdown and collapsing thinking blocks change the content height
  // without a state update, so keep the viewport pinned while the user follows.
  useEffect(() => {
    const scroller = scrollRef.current;
    const content = contentRef.current;
    if (!scroller || !content) return undefined;
    const observer = new ResizeObserver(() => {
      if (!stickToBottomRef.current) return;
      scroller.scrollTop = scroller.scrollHeight;
    });
    observer.observe(content);
    return () => observer.disconnect();
  }, []);

  useEffect(
    () => () => {
      if (userScrollTimerRef.current != null) {
        window.clearTimeout(userScrollTimerRef.current);
      }
    },
    [],
  );

  const setTimelineRows = (
    updater: (previous: ChatTimelineRow[]) => ChatTimelineRow[],
  ) => {
    const next = updater(timelineRef.current);
    timelineRef.current = next;
    setTimeline(next);
  };

  const bumpCursors = (rows: ChatTimelineRow[]) => {
    for (const row of rows) {
      if (!Number.isFinite(row.seq) || row.seq <= 0) continue;
      oldestSeqRef.current =
        oldestSeqRef.current == null
          ? row.seq
          : Math.min(oldestSeqRef.current, row.seq);
      newestSeqRef.current =
        newestSeqRef.current == null
          ? row.seq
          : Math.max(newestSeqRef.current, row.seq);
    }
  };

  const mergeRows = (rows: ChatTimelineRow[]) => {
    if (!rows.length) return;
    setTimelineRows((previous) => mergeTimelineRows(previous, rows));
    bumpCursors(rows);
  };

  const refreshTail = async (sid: number) => {
    if (!token) return [];
    try {
      const page = await getChatTimeline(token, sid, { limit: 50 });
      if (sessionRef.current !== sid) return [];
      mergeRows(Array.isArray(page?.rows) ? page.rows : []);
      return Array.isArray(page?.rows) ? page.rows : [];
    } catch {
      return [];
    }
  };

  const refreshLatest = async (sid: number) => {
    if (!token) return;
    let more = false;
    let rounds = 0;
    do {
      try {
        const page: ChatTimelinePage = await getChatTimeline(token, sid, {
          afterSeq: newestSeqRef.current ?? undefined,
          limit: 50,
        });
        if (sessionRef.current !== sid) return;
        const rows = Array.isArray(page?.rows) ? page.rows : [];
        const before = newestSeqRef.current;
        mergeRows(rows);
        more = Boolean(page?.hasMore);
        if (!rows.length || newestSeqRef.current === before) break;
      } catch {
        break;
      }
    } while (more && ++rounds < 10);
  };

  const refreshRuntimeState = async (sid: number) => {
    if (!token) return;
    try {
      const state: ChatRuntimeState = await getChatRuntimeState(token, sid);
      if (sessionRef.current !== sid) return;
      const running = Array.isArray(state?.blockReasons)
        ? state.blockReasons.includes(RUNNING)
        : false;
      setBusy(running);
      if (!running) {
        void refreshTail(sid);
      }
    } catch {
      // Keep the last known state; SSE terminal events still unlock the composer.
    }
  };

  /** Answers one clarification card; the parked run resumes on the same SSE stream. */
  const respondClarification = async ({
    runId,
    clarificationId,
    response,
  }: {
    runId?: number | null;
    clarificationId: string;
    response: string;
  }) => {
    const sid = sessionRef.current;
    if (!token || !sid || !runId) {
      throw new Error('clarification is not ready');
    }
    await clarifyRun(token, sid, runId, response, clarificationId);
    // Unlock the composer immediately; the SSE refresh confirms the state.
    setTimelineRows((previous) =>
      previous.map((row) =>
        row.kind === 'clarification' &&
        String(row.content?.clarificationId ?? '') === clarificationId
          ? {
              ...row,
              state: 'ANSWERED',
              content: {
                ...(row.content ?? {}),
                state: 'ANSWERED',
                response,
              },
            }
          : row,
      ),
    );
    setBusy(true);
    void refreshRuntimeState(sid);
    void refreshTail(sid);
  };

  // Safety net: an SSE stream can stall behind a proxy or after a hot reload.
  // While a run is active, poll the authoritative tail/state so the timeline
  // never freezes without any feedback.
  useEffect(() => {
    if (!busy || !token) return undefined;
    const sid = sessionRef.current;
    if (!sid) return undefined;
    const tailTimer = window.setInterval(() => {
      if (sessionRef.current === sid) void refreshTail(sid);
    }, 5000);
    const stateTimer = window.setInterval(() => {
      if (sessionRef.current === sid) void refreshRuntimeState(sid);
    }, 10000);
    return () => {
      window.clearInterval(tailTimer);
      window.clearInterval(stateTimer);
    };
  }, [busy, token]);

  const saveRunAnalysis = async (sid: number, runId: number) => {
    if (!runId || savedRunsRef.current.has(runId)) return;
    const rows = timelineRef.current.filter(
      (row) => Number(row.runId) === runId,
    );
    const assistantRows = rows.filter((row) => row.kind === 'assistant');
    const finalReply = assistantRows
      .map((row) => String(row.content?.reply ?? '').trim())
      .filter(Boolean)
      .pop();
    const fallbackReply = rows
      .filter((row) => row.kind === 'tool')
      .map(finishSummary)
      .filter(Boolean)
      .pop();
    const question = pendingQuestionRef.current.trim();
    const answer = finalReply || fallbackReply;
    if (!answer || !question) return;
    savedRunsRef.current.add(runId);
    const toolCalls = rows
      .filter((row) => row.kind === 'tool')
      .map((row) => ({
        title: row.title,
        state: row.state,
        content: row.content,
      }));
    try {
      await createAnalysis(token, {
        question,
        answer,
        sessionId: sid,
        runId,
        datasetVersionId: datasetVersionId || undefined,
        toolCalls: toolCalls.length ? JSON.stringify(toolCalls) : undefined,
      });
    } catch {
      savedRunsRef.current.delete(runId);
    }
  };

  const finishRun = async (sid: number, runId?: number) => {
    setBusy(false);
    setPreparingTool(null);
    await refreshTail(sid);
    if (runId) {
      await saveRunAnalysis(sid, runId);
    }
  };

  const scheduleToolRefresh = (sid: number) => {
    if (toolRefreshTimerRef.current != null) return;
    toolRefreshTimerRef.current = window.setTimeout(() => {
      toolRefreshTimerRef.current = null;
      void refreshTail(sid);
    }, 350);
  };

  const handlePayload = (payload: unknown) => {
    const sid = sessionRef.current;
    if (!sid) return;
    const event = normalizeChatEvent(payload);
    if (event.type === 'content' || event.type === 'thinking') {
      if (
        event.runId &&
        activeRunRef.current &&
        event.runId !== activeRunRef.current
      ) {
        return;
      }
      setTimelineRows((previous) =>
        appendAssistantDelta(previous, {
          seq: event.seq,
          runId: event.runId ?? activeRunRef.current ?? undefined,
          field: event.type === 'content' ? 'reply' : 'thinking',
          text: event.text,
        }),
      );
      return;
    }
    if (event.type === 'tool_preparing') {
      setPreparingTool({ name: event.name });
      return;
    }
    if (event.type === 'tool') {
      setPreparingTool(null);
      scheduleToolRefresh(sid);
      return;
    }
    if (event.type === 'run') {
      if (event.runId) activeRunRef.current = event.runId;
      if (event.status === 'running' || event.status === 'waiting') {
        setBusy(true);
        return;
      }
      if (event.status === 'awaiting') {
        setBusy(false);
        void refreshTail(sid);
        return;
      }
      void finishRun(sid, event.runId ?? activeRunRef.current ?? undefined);
      return;
    }
    if (event.type === 'run_status') {
      mergeRows([event.row]);
      if (
        ['COMPLETED', 'FAILED', 'CANCELLED'].includes(String(event.row.state))
      ) {
        setBusy(false);
      }
      return;
    }
    if (event.type === 'clarification') {
      setTimelineRows((previous) => mergeClarificationRow(previous, event.row));
      setBusy(false);
      return;
    }
    if (event.type === 'compaction') {
      mergeRows([
        {
          seq: event.seq ?? localSeqRef.current--,
          kind: 'compaction',
          state: event.status === 'completed' ? COMPLETED : 'RUNNING',
          title: event.title,
          content: { text: event.text, state: event.status },
        },
      ]);
    }
  };
  handlePayloadRef.current = handlePayload;

  const connect = (sid: number) => {
    if (!token) return;
    sseClosedRef.current = false;
    sseAbortRef.current?.abort();
    const controller = new AbortController();
    sseAbortRef.current = controller;
    void connectChatStream(
      token,
      sid,
      {
        onOpen: () => {
          if (sseClosedRef.current) return;
          const reconnect = reconnectAttemptRef.current > 0;
          reconnectAttemptRef.current = 0;
          if (reconnect) {
            void refreshLatest(sid);
            void refreshRuntimeState(sid);
          }
        },
        onMessage: (payload) => {
          if (sessionRef.current !== sid) return;
          handlePayloadRef.current(payload);
        },
        onError: () => {
          if (sseClosedRef.current || controller.signal.aborted) return;
          reconnectAttemptRef.current += 1;
          const delay = Math.min(
            1000 * 2 ** reconnectAttemptRef.current,
            15_000,
          );
          reconnectTimerRef.current = window.setTimeout(() => {
            reconnectTimerRef.current = null;
            if (!sseClosedRef.current && sessionRef.current === sid) {
              connect(sid);
            }
          }, delay);
        },
      },
      controller.signal,
    );
  };

  const loadTimeline = async (sid: number, limit = 30) => {
    if (!token) return;
    try {
      const page = await getChatTimeline(token, sid, { limit });
      if (sessionRef.current !== sid) return;
      const rows = Array.isArray(page?.rows) ? page.rows : [];
      setTimelineRows(() => rows);
      timelineRef.current = rows;
      oldestSeqRef.current = null;
      newestSeqRef.current = null;
      bumpCursors(rows);
      setHasMore(Boolean(page?.hasMore));
    } catch {
      // Invalid session: clear the stored key so the next send starts a new session.
      localStorage.removeItem(sessionKey);
      sessionRef.current = null;
      setSessionId(null);
      setTimelineRows(() => []);
    }
  };

  const loadOlder = async () => {
    const sid = sessionRef.current;
    if (!token || !sid || oldestSeqRef.current == null) return;
    setLoadingOlder(true);
    try {
      const page = await getChatTimeline(token, sid, {
        beforeSeq: oldestSeqRef.current,
        limit: 20,
      });
      if (sessionRef.current !== sid) return;
      const rows = Array.isArray(page?.rows) ? page.rows : [];
      mergeRows(rows);
      setHasMore(Boolean(page?.hasMore));
    } finally {
      setLoadingOlder(false);
    }
  };

  const disconnect = () => {
    sseClosedRef.current = true;
    sseAbortRef.current?.abort();
    sseAbortRef.current = null;
    if (reconnectTimerRef.current != null) {
      window.clearTimeout(reconnectTimerRef.current);
      reconnectTimerRef.current = null;
    }
    if (toolRefreshTimerRef.current != null) {
      window.clearTimeout(toolRefreshTimerRef.current);
      toolRefreshTimerRef.current = null;
    }
  };

  useEffect(() => {
    if (!token || !sceneId) return;
    requestEpochRef.current += 1;
    const stored = Number(localStorage.getItem(sessionKey) ?? 0);
    disconnect();
    stickToBottomRef.current = true;
    setTimelineRows(() => []);
    setBusy(false);
    setPreparingTool(null);
    newestSeqRef.current = null;
    oldestSeqRef.current = null;
    if (Number.isFinite(stored) && stored > 0) {
      sessionRef.current = stored;
      setSessionId(stored);
      void loadTimeline(stored);
      connect(stored);
      void refreshRuntimeState(stored);
    } else {
      sessionRef.current = null;
      setSessionId(null);
    }
    return () => {
      disconnect();
    };
  }, [token, sceneId, sessionKey]);

  useEffect(
    () => () => {
      disconnect();
    },
    [],
  );

  useEffect(() => {
    const pending = localStorage.getItem('insight.pendingQuestion');
    if (pending) {
      localStorage.removeItem('insight.pendingQuestion');
      setDraft(pending);
    }
  }, []);

  const loadRecent = () => {
    if (!token) return;
    setRecentLoading(true);
    getAnalyses(token)
      .then((items) => setRecent(items.slice(0, 5)))
      .catch(() => setRecent([]))
      .finally(() => setRecentLoading(false));
  };

  const toggleRecent = () => {
    const next = !recentOpen;
    setRecentOpen(next);
    if (next) loadRecent();
  };

  const newChat = () => {
    disconnect();
    stickToBottomRef.current = true;
    setSessionsOpen(false);
    localStorage.removeItem(sessionKey);
    sessionRef.current = null;
    setSessionId(null);
    setTimelineRows(() => []);
    setBusy(false);
    setPreparingTool(null);
    pendingQuestionRef.current = '';
    activeRunRef.current = null;
    newestSeqRef.current = null;
    oldestSeqRef.current = null;
    setError(null);
  };

  // The shell header owns the "new chat" action; it navigates with a fresh
  // `?new=` token so already-mounted chat state is cleared exactly once.
  const newChatToken = new URLSearchParams(location.search).get('new');
  const handledNewChatRef = useRef<string | null>(null);
  useEffect(() => {
    if (!newChatToken || handledNewChatRef.current === newChatToken) return;
    handledNewChatRef.current = newChatToken;
    newChat();
  }, [newChatToken]);

  // Same handshake for the shell header's "past conversations" action.
  const sessionsToken = new URLSearchParams(location.search).get('sessions');
  useEffect(() => {
    if (!sessionsToken || handledSessionsTokenRef.current === sessionsToken) {
      return;
    }
    handledSessionsTokenRef.current = sessionsToken;
    setSessionsOpen(true);
  }, [sessionsToken]);

  useEffect(() => {
    if (!sessionsOpen || !token) return undefined;
    let active = true;
    const scene = Number(sceneId);
    setSessionsLoading(true);
    listChatSessions(token, { limit: SESSION_LIST_LIMIT })
      .then((items) => {
        if (!active) return;
        const list = Array.isArray(items) ? items : [];
        setSessions(
          list.filter((item) => {
            if (!item?.id) return false;
            if (!Number.isFinite(scene) || scene <= 0) return true;
            // Scene sessions carry `sceneId` in context_data; other apps share
            // the same instance but must not leak into this history list.
            return sceneOfSession(item.contextData) === scene;
          }),
        );
      })
      .catch(() => {
        if (active) setSessions([]);
      })
      .finally(() => {
        if (active) setSessionsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [sessionsOpen, token, sceneId]);

  const openSession = (id: number) => {
    if (!Number.isFinite(id) || id <= 0) return;
    disconnect();
    stickToBottomRef.current = true;
    savedRunsRef.current.clear();
    sessionRef.current = id;
    setSessionId(id);
    localStorage.setItem(sessionKey, String(id));
    setTimelineRows(() => []);
    setBusy(false);
    setPreparingTool(null);
    setError(null);
    pendingQuestionRef.current = '';
    activeRunRef.current = null;
    newestSeqRef.current = null;
    oldestSeqRef.current = null;
    setSessionsOpen(false);
    void loadTimeline(id);
    connect(id);
    void refreshRuntimeState(id);
  };

  const send = async (text = draft) => {
    const question = text.trim();
    const scene = Number(sceneId);
    if (!token) {
      setError(t('pages.chat.noToken'));
      return;
    }
    if (!question || busy || hasPendingClarification) return;
    if (!Number.isFinite(scene) || scene <= 0) {
      setError(t('pages.chat.noScene'));
      return;
    }
    setError(null);
    setBusy(true);
    stickToBottomRef.current = true;
    setDraft('');
    setPreparingTool(null);
    pendingQuestionRef.current = question;
    activeRunRef.current = null;
    setTimelineRows((previous) => [
      ...previous,
      {
        seq: localSeqRef.current--,
        kind: 'user',
        state: COMPLETED,
        content: { text: question },
      },
    ]);
    try {
      let sid = sessionRef.current;
      if (!sid) {
        sid = (await createChatSession(token, scene)).sessionId;
        sessionRef.current = sid;
        setSessionId(sid);
        localStorage.setItem(sessionKey, String(sid));
        connect(sid);
      } else if (!sseAbortRef.current) {
        connect(sid);
      }
      const sent = await sendChatMessage(token, sid, question);
      if (sent.runId) activeRunRef.current = sent.runId;
      window.setTimeout(() => {
        if (sessionRef.current === sid) void refreshLatest(sid);
      }, 300);
    } catch {
      setBusy(false);
      setError(t('pages.chat.sendFailed'));
    }
  };

  const composer = (
    <div
      style={{
        background: '#fff',
        border: '1px solid #e5e7eb',
        borderRadius: 16,
        boxShadow: '0 6px 20px rgba(15, 23, 42, 0.06)',
        padding: '8px 10px 6px 12px',
      }}
    >
      {hasPendingClarification ? (
        <div
          style={{
            padding: '2px 2px 6px',
            color: '#b45309',
            fontSize: 12,
          }}
        >
          {t('pages.chat.clarification.pendingHint')}
        </div>
      ) : null}
      <Input.TextArea
        variant="borderless"
        value={draft}
        disabled={hasPendingClarification}
        onChange={(event) => setDraft(event.target.value)}
        placeholder={t('pages.chat.heroPlaceholder')}
        autoSize={{ minRows: 1, maxRows: 4 }}
        style={{
          padding: 0,
          fontSize: 13,
          resize: 'none',
          outline: 'none',
          boxShadow: 'none',
        }}
        onPressEnter={(event) => {
          if (!event.shiftKey) {
            event.preventDefault();
            void send();
          }
        }}
      />
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 2,
          marginTop: 2,
        }}
      >
        {[
          {
            key: 'attach',
            icon: <PaperClipOutlined />,
            label: 'pages.chat.attach',
          },
          {
            key: 'image',
            icon: <PictureOutlined />,
            label: 'pages.chat.image',
          },
          { key: 'voice', icon: <AudioOutlined />, label: 'pages.chat.voice' },
        ].map((item) => (
          <Tooltip
            key={item.key}
            title={`${t(item.label)} · ${t('pages.chat.notConnected')}`}
          >
            <Button
              type="text"
              size="small"
              icon={item.icon}
              disabled
              style={{ color: '#94a3b8' }}
            />
          </Tooltip>
        ))}
        <span style={{ flex: 1 }} />
        <Button
          type="text"
          size="small"
          onClick={() => navigate('/datasources')}
          style={{ color: '#64748b', fontSize: 12 }}
        >
          {t('pages.chat.supplementData')}
        </Button>
        <Tooltip title={t('pages.chat.send')}>
          <Button
            type="primary"
            shape="circle"
            size="small"
            icon={<ArrowUpOutlined />}
            loading={busy}
            disabled={hasPendingClarification || (!draft.trim() && !busy)}
            onClick={() => void send()}
            style={{ width: 30, height: 30, marginLeft: 4 }}
          />
        </Tooltip>
      </div>
    </div>
  );

  return (
    <div
      style={{
        height: '100%',
        display: 'flex',
        flexDirection: 'column',
        overflow: 'hidden',
        padding: '18px 24px 8px',
      }}
    >
      <div
        style={{
          width: '100%',
          maxWidth: 900,
          margin: '0 auto',
          flex: '1 1 auto',
          minHeight: 0,
          display: 'flex',
          flexDirection: 'column',
        }}
      >
        <div
          ref={scrollRef}
          onScroll={handleScroll}
          onWheel={markUserScrollIntent}
          onPointerDown={markUserScrollIntent}
          onTouchMove={markUserScrollIntent}
          style={{
            flex: '1 1 auto',
            minHeight: 0,
            overflowY: 'auto',
            paddingRight: 4,
          }}
        >
          <div ref={contentRef}>
            {!hasConversation ? (
              <div style={{ textAlign: 'center', marginBottom: 26 }}>
                <div
                  style={{
                    width: 52,
                    height: 52,
                    margin: '0 auto 16px',
                    borderRadius: 14,
                    border: '1px solid #dbeafe',
                    background: '#f5f9ff',
                    color: PRIMARY,
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontSize: 24,
                  }}
                >
                  <RobotOutlined />
                </div>
                <Typography.Title
                  level={1}
                  style={{ margin: 0, fontSize: 28, letterSpacing: '-0.5px' }}
                >
                  {t('pages.chat.heroTitle')}
                </Typography.Title>
                <Typography.Paragraph
                  type="secondary"
                  style={{ margin: '8px 0 0', fontSize: 13 }}
                >
                  {t('pages.chat.heroSubtitle')}
                </Typography.Paragraph>
              </div>
            ) : null}

            {error ? (
              <Alert
                type="warning"
                showIcon
                style={{ marginBottom: 14 }}
                title={t('pages.chat.errorTitle')}
                description={error}
              />
            ) : null}

            {hasConversation ? (
              <div style={{ marginBottom: 16 }}>
                <ChatTimeline
                  rows={timeline}
                  preparingTool={preparingTool}
                  hasMore={hasMore}
                  loadingOlder={loadingOlder}
                  onLoadOlder={() => void loadOlder()}
                  onRespondClarification={respondClarification}
                />
              </div>
            ) : null}

            {!hasConversation ? (
              <>
                <div
                  style={{
                    display: 'flex',
                    flexWrap: 'wrap',
                    justifyContent: 'center',
                    gap: 10,
                    marginTop: 18,
                  }}
                >
                  {SUGGESTIONS.map((key) => (
                    <Button
                      key={key}
                      onClick={() => setDraft(t(key))}
                      style={{
                        borderRadius: 999,
                        color: '#475569',
                        borderColor: '#e5e7eb',
                        background: '#fff',
                      }}
                    >
                      <Space size={6}>
                        {t(key)}
                        <ArrowUpOutlined rotate={45} style={{ fontSize: 11 }} />
                      </Space>
                    </Button>
                  ))}
                </div>

                <div style={{ marginTop: 36 }}>
                  <Button
                    type="text"
                    onClick={toggleRecent}
                    style={{ paddingInline: 0, color: '#334155' }}
                  >
                    <Space size={6}>
                      <RightOutlined
                        style={{
                          fontSize: 10,
                          transition: 'transform .2s',
                          transform: recentOpen ? 'rotate(90deg)' : 'none',
                        }}
                      />
                      {t('pages.chat.recent')}
                    </Space>
                  </Button>
                  {recentOpen ? (
                    <div style={{ marginTop: 8 }}>
                      {recentLoading ? (
                        <Spin size="small" />
                      ) : recent.length ? (
                        recent.map((item) => (
                          <Button
                            key={item.id}
                            type="link"
                            block
                            style={{
                              textAlign: 'left',
                              color: '#475569',
                              paddingInline: 0,
                            }}
                            onClick={() => navigate(`/analysis/${item.id}`)}
                          >
                            {item.question}
                          </Button>
                        ))
                      ) : (
                        <Typography.Text type="secondary">
                          {t('pages.chat.recentEmpty')}
                        </Typography.Text>
                      )}
                    </div>
                  ) : null}
                </div>

                <div
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 16,
                    marginTop: 34,
                    paddingTop: 14,
                    borderTop: '1px solid #f0f2f5',
                    color: '#8c8c8c',
                    fontSize: 12,
                  }}
                >
                  <span>
                    {t('pages.chat.dataVersion', {
                      version: datasetVersionId || '-',
                    })}
                  </span>
                  <span style={{ flex: 1, textAlign: 'center' }}>
                    {t('pages.chat.traceable')}
                  </span>
                  <Button
                    type="link"
                    size="small"
                    onClick={() => navigate('/model')}
                    style={{ paddingInline: 0 }}
                  >
                    {t('pages.chat.dataScope')}
                  </Button>
                </div>
              </>
            ) : null}
          </div>
        </div>
        <div style={{ flex: '0 0 auto', paddingTop: 8 }}>{composer}</div>
      </div>

      <Drawer
        title={t('pages.chat.sessions.title')}
        open={sessionsOpen}
        onClose={() => setSessionsOpen(false)}
        size={360}
      >
        <List
          loading={sessionsLoading}
          dataSource={sessions}
          locale={{ emptyText: t('pages.chat.sessions.empty') }}
          renderItem={(item) => {
            const current = item.id === sessionId;
            const label =
              item.summary?.trim() ||
              item.title ||
              t('pages.chat.sessions.noTitle', { id: item.id });
            return (
              <List.Item
                onClick={() => openSession(item.id)}
                style={{
                  cursor: 'pointer',
                  padding: '8px 10px',
                  borderRadius: 8,
                  background: current ? '#f0f7ff' : undefined,
                }}
              >
                <List.Item.Meta
                  title={<span style={{ fontSize: 13 }}>{label}</span>}
                  description={
                    item.agentInstanceId
                      ? `#${item.id} · ${
                          item.agentInstanceName
                            ? `${item.agentInstanceName} · `
                            : ''
                        }${item.updatedAt ?? item.createdAt ?? ''}`
                      : `#${item.id} · ${item.updatedAt ?? item.createdAt ?? ''}`
                  }
                />
                {current ? (
                  <Tag color="blue">{t('pages.chat.sessions.current')}</Tag>
                ) : null}
              </List.Item>
            );
          }}
        />
      </Drawer>
    </div>
  );
}

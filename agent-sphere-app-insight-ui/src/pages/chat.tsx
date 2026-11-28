import {
  ArrowUpOutlined,
  AudioOutlined,
  DatabaseOutlined,
  PaperClipOutlined,
  PictureOutlined,
  RightOutlined,
  RobotOutlined,
  SettingOutlined,
} from '@ant-design/icons';
import { useIntl, useNavigate } from '@umijs/max';
import {
  Alert,
  Button,
  Divider,
  Input,
  Modal,
  Space,
  Spin,
  Tooltip,
  Typography,
} from 'antd';
import { useEffect, useRef, useState } from 'react';
import { Markdown } from '@/components/Markdown';
import {
  createChatSession,
  sendChatMessage,
  streamSession,
} from '@/services/chat';
import {
  type AnalysisItem,
  createAnalysis,
  getAnalyses,
} from '@/services/insight';
import { useShell } from '@/shell/context';

interface ChatMessage {
  id: string;
  role: 'user' | 'assistant';
  text: string;
}

const SCENE_KEY = 'insight.chatSceneId';
const DATASET_VERSION_KEY = 'insight.datasetVersionId';
const PERIOD_KEY = 'insight.period';
const STREAM_TIMEOUT_MS = 120_000;
const PRIMARY = '#1677ff';
const SUGGESTIONS = [
  'pages.chat.suggestion.profit',
  'pages.chat.suggestion.business',
  'pages.chat.suggestion.focus',
  'pages.chat.suggestion.discount',
  'pages.chat.suggestion.order',
  'pages.chat.suggestion.cash',
];

let messageSeq = 0;
const nextMessageId = () => `m${Date.now()}-${messageSeq++}`;

export default function ChatPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [sceneId, setSceneId] = useState(localStorage.getItem(SCENE_KEY) ?? '');
  const [sceneDraft, setSceneDraft] = useState(sceneId);
  const [sceneOpen, setSceneOpen] = useState(false);
  const [sessionId, setSessionId] = useState<number | null>(null);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedId, setSavedId] = useState<number | null>(null);
  const [recentOpen, setRecentOpen] = useState(false);
  const [recent, setRecent] = useState<AnalysisItem[]>([]);
  const [recentLoading, setRecentLoading] = useState(false);
  const [period] = useState(
    () =>
      localStorage.getItem(PERIOD_KEY) ?? new Date().toISOString().slice(0, 7),
  );
  const abortRef = useRef<AbortController | null>(null);
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const datasetVersionId = Number(
    localStorage.getItem(DATASET_VERSION_KEY) ?? 0,
  );
  const hasConversation = messages.length > 0;

  useEffect(
    () => () => {
      abortRef.current?.abort();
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
    if (next) {
      loadRecent();
    }
  };

  const saveScene = () => {
    localStorage.setItem(SCENE_KEY, sceneDraft.trim());
    setSceneId(sceneDraft.trim());
    setSceneOpen(false);
  };

  const send = async (text = draft) => {
    const question = text.trim();
    const scene = Number(sceneId);
    if (!token) {
      setError(t('pages.chat.noToken'));
      return;
    }
    if (!question) {
      return;
    }
    if (!Number.isFinite(scene) || scene <= 0) {
      setError(t('pages.chat.noScene'));
      return;
    }
    setError(null);
    setBusy(true);
    setDraft('');
    setSavedId(null);
    setMessages((previous) => [
      ...previous,
      { id: nextMessageId(), role: 'user', text: question },
    ]);
    let assistantText = '';
    const controller = new AbortController();
    abortRef.current = controller;
    const timeout = window.setTimeout(
      () => controller.abort(),
      STREAM_TIMEOUT_MS,
    );
    try {
      const activeSession =
        sessionId ?? (await createChatSession(token, scene)).sessionId;
      setSessionId(activeSession);
      setMessages((previous) => [
        ...previous,
        { id: nextMessageId(), role: 'assistant', text: '' },
      ]);
      const streaming = streamSession(
        token,
        activeSession,
        (delta) => {
          assistantText += delta;
          setMessages((previous) => {
            const next = [...previous];
            const last = next[next.length - 1];
            next[next.length - 1] = { ...last, text: last.text + delta };
            return next;
          });
        },
        controller.signal,
      );
      const sent = await sendChatMessage(token, activeSession, question);
      await streaming;
      if (assistantText.trim()) {
        const saved = await createAnalysis(token, {
          question,
          answer: assistantText,
          sessionId: activeSession,
          runId: sent.runId,
          datasetVersionId: datasetVersionId || undefined,
        });
        setSavedId(saved.id);
      }
    } catch {
      if (!controller.signal.aborted) {
        setError(t('pages.chat.sendFailed'));
      }
    } finally {
      window.clearTimeout(timeout);
      abortRef.current = null;
      setBusy(false);
    }
  };

  const messageBubble = (message: ChatMessage) => {
    if (message.role === 'user') {
      return (
        <div
          key={message.id}
          style={{
            display: 'flex',
            justifyContent: 'flex-end',
            marginBottom: 14,
          }}
        >
          <div
            style={{
              maxWidth: '78%',
              padding: '10px 14px',
              borderRadius: 14,
              background: '#e6f0ff',
              color: '#1f2937',
              fontSize: 15,
              lineHeight: 1.7,
              whiteSpace: 'pre-wrap',
            }}
          >
            {message.text}
          </div>
        </div>
      );
    }
    return (
      <div
        key={message.id}
        style={{ display: 'flex', gap: 10, marginBottom: 18 }}
      >
        <div
          style={{
            width: 28,
            height: 28,
            borderRadius: 8,
            background: '#eef4ff',
            color: PRIMARY,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            flex: '0 0 auto',
          }}
        >
          <RobotOutlined />
        </div>
        <div
          style={{
            maxWidth: '82%',
            flex: 1,
            color: '#1f2937',
            fontSize: 15,
            lineHeight: 1.75,
          }}
        >
          {message.text ? (
            <Markdown>{message.text}</Markdown>
          ) : (
            <Space size={8}>
              <Spin size="small" />
              <Typography.Text type="secondary">
                {t('pages.chat.waiting')}
              </Typography.Text>
            </Space>
          )}
        </div>
      </div>
    );
  };

  const composer = (
    <div
      style={{
        background: '#fff',
        border: '1px solid #e5e7eb',
        borderRadius: 18,
        boxShadow: '0 10px 32px rgba(15, 23, 42, 0.07)',
        padding: '16px 18px 0',
      }}
    >
      <Input.TextArea
        variant="borderless"
        value={draft}
        onChange={(event) => setDraft(event.target.value)}
        placeholder={t('pages.chat.heroPlaceholder')}
        autoSize={{ minRows: 3, maxRows: 8 }}
        style={{ padding: 0, fontSize: 15, resize: 'none' }}
        onPressEnter={(event) => {
          if (!event.shiftKey) {
            event.preventDefault();
            void send();
          }
        }}
      />
      <Space size={8} style={{ margin: '10px 0 14px' }} wrap>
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
          <Tooltip key={item.key} title={t('pages.chat.notConnected')}>
            <span>
              <Button size="small" icon={item.icon} disabled>
                {t(item.label)}
              </Button>
            </span>
          </Tooltip>
        ))}
      </Space>
      <Divider style={{ margin: 0 }} />
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 12,
          padding: '10px 0',
        }}
      >
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          {t('pages.chat.confirmScope', {
            period,
            version: datasetVersionId || '-',
          })}
        </Typography.Text>
        <span style={{ flex: 1 }} />
        <Button type="link" size="small" onClick={() => navigate('/settings')}>
          {t('pages.chat.editScope')}
        </Button>
      </div>
      <Divider style={{ margin: 0 }} />
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 12,
          padding: '12px 0',
        }}
      >
        <Button
          type="text"
          size="small"
          icon={<DatabaseOutlined />}
          onClick={() => {
            setSceneDraft(sceneId);
            setSceneOpen(true);
          }}
          style={{ color: '#64748b', paddingInline: 0 }}
        >
          {sceneId
            ? t('pages.chat.sceneConnected')
            : t('pages.chat.sceneUnset')}
        </Button>
        <span style={{ flex: 1 }} />
        <Button
          type="primary"
          size="large"
          loading={busy}
          onClick={() => void send()}
          style={{ minWidth: 128, height: 42, borderRadius: 10 }}
        >
          <Space size={6}>
            {t('pages.chat.send')}
            <ArrowUpOutlined />
          </Space>
        </Button>
        <span style={{ flex: 1 }} />
        <Button
          type="link"
          size="small"
          onClick={() => navigate('/datasources')}
        >
          {t('pages.chat.supplementData')}
        </Button>
      </div>
    </div>
  );

  return (
    <div style={{ padding: '36px 24px 48px' }}>
      <div style={{ maxWidth: 900, margin: '0 auto' }}>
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
              style={{ margin: 0, fontSize: 34, letterSpacing: '-0.5px' }}
            >
              {t('pages.chat.heroTitle')}
            </Typography.Title>
            <Typography.Paragraph
              type="secondary"
              style={{ margin: '10px 0 0', fontSize: 15 }}
            >
              {t('pages.chat.heroSubtitle')}
            </Typography.Paragraph>
          </div>
        ) : (
          <div style={{ marginBottom: 18 }}>
            <Space size={8}>
              <RobotOutlined style={{ color: PRIMARY }} />
              <Typography.Text strong>
                {t('pages.chat.heroTitle')}
              </Typography.Text>
              <Button
                type="link"
                size="small"
                onClick={() => {
                  setMessages([]);
                  setSessionId(null);
                  setSavedId(null);
                }}
              >
                {t('pages.chat.newChat')}
              </Button>
            </Space>
          </div>
        )}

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
          <div
            style={{
              background: '#fff',
              border: '1px solid #f0f2f5',
              borderRadius: 16,
              padding: '18px 20px',
              marginBottom: 16,
            }}
          >
            {messages.map(messageBubble)}
            {savedId ? (
              <div style={{ textAlign: 'right' }}>
                <Button
                  type="link"
                  size="small"
                  onClick={() => navigate(`/analysis/${savedId}`)}
                >
                  {t('pages.chat.savedAs', { id: savedId })}
                </Button>
              </div>
            ) : null}
          </div>
        ) : null}

        {composer}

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

      <Modal
        open={sceneOpen}
        title={
          <Space size={8}>
            <SettingOutlined />
            {t('pages.chat.sceneTitle')}
          </Space>
        }
        okText={t('pages.chat.saveScene')}
        onOk={saveScene}
        onCancel={() => setSceneOpen(false)}
      >
        <Typography.Paragraph type="secondary">
          {t('pages.chat.sceneHint')}
        </Typography.Paragraph>
        <Input
          value={sceneDraft}
          onChange={(event) => setSceneDraft(event.target.value)}
          placeholder={t('pages.chat.scenePlaceholder')}
        />
      </Modal>
    </div>
  );
}

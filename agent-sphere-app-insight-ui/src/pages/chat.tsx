import { useIntl } from '@umijs/max';
import { Alert, Button, Card, Input, Space, Typography } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  createChatSession,
  sendChatMessage,
  streamSession,
} from '@/services/chat';
import { createAnalysis } from '@/services/insight';
import { useShell } from '@/shell/context';

interface ChatMessage {
  id: string;
  role: 'user' | 'assistant';
  text: string;
}

const SCENE_KEY = 'insight.chatSceneId';
const STREAM_TIMEOUT_MS = 60_000;

let messageSeq = 0;
const nextMessageId = () => `m${Date.now()}-${messageSeq++}`;

export default function ChatPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [sceneId, setSceneId] = useState(localStorage.getItem(SCENE_KEY) ?? '');
  const [sessionId, setSessionId] = useState<number | null>(null);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedId, setSavedId] = useState<number | null>(null);
  const abortRef = useRef<AbortController | null>(null);
  const t = (id: string) => intl.formatMessage({ id });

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

  const saveScene = () => {
    localStorage.setItem(SCENE_KEY, sceneId.trim());
  };

  const send = async () => {
    const text = draft.trim();
    const scene = Number(sceneId);
    if (!token || !text) {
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
      { id: nextMessageId(), role: 'user', text },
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
      const sent = await sendChatMessage(token, activeSession, text);
      await streaming;
      if (assistantText.trim()) {
        const saved = await createAnalysis(token, {
          question: text,
          answer: assistantText,
          sessionId: activeSession,
          runId: sent.runId,
          datasetVersionId:
            Number(localStorage.getItem('insight.datasetVersionId')) ||
            undefined,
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

  return (
    <PageShell title={t('menu.ask')} description={t('pages.ask.description')}>
      <Space style={{ marginBottom: 12 }}>
        <Input
          value={sceneId}
          onChange={(event) => setSceneId(event.target.value)}
          placeholder={t('pages.chat.scenePlaceholder')}
          style={{ width: 280 }}
        />
        <Button onClick={saveScene}>{t('pages.chat.saveScene')}</Button>
      </Space>

      {error ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.chat.errorTitle')}
          description={error}
        />
      ) : null}

      <Card size="small" style={{ marginBottom: 12 }}>
        {messages.length === 0 ? (
          <Typography.Text type="secondary">
            {t('pages.chat.empty')}
          </Typography.Text>
        ) : (
          messages.map((message) => (
            <Typography.Paragraph key={message.id} style={{ marginBottom: 8 }}>
              <Typography.Text strong>
                {message.role === 'user'
                  ? t('pages.chat.roleUser')
                  : t('pages.chat.roleAssistant')}
                :
              </Typography.Text>{' '}
              {message.text || t('pages.chat.waiting')}
            </Typography.Paragraph>
          ))
        )}
      </Card>

      {savedId ? (
        <Typography.Text
          type="secondary"
          style={{ display: 'block', marginBottom: 8 }}
        >
          {t('pages.ask.saved')} #{savedId}
        </Typography.Text>
      ) : null}

      <Space.Compact style={{ width: '100%' }}>
        <Input.TextArea
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          placeholder={t('pages.chat.placeholder')}
          autoSize={{ minRows: 1, maxRows: 4 }}
          onPressEnter={(event) => {
            if (!event.shiftKey) {
              event.preventDefault();
              void send();
            }
          }}
        />
        <Button type="primary" loading={busy} onClick={() => void send()}>
          {t('pages.chat.send')}
        </Button>
      </Space.Compact>
    </PageShell>
  );
}

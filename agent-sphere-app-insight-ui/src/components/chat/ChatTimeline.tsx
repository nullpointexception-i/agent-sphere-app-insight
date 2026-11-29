import {
  CheckCircleOutlined,
  ClockCircleOutlined,
  CloseCircleOutlined,
  DownOutlined,
  LoadingOutlined,
  RightOutlined,
  ToolOutlined,
} from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import { Button, Divider, Space, Tag, Typography } from 'antd';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Markdown } from '@/components/Markdown';
import type { ChatTimelineRow } from '@/services/chat';
import styles from './ChatTimeline.module.css';
import {
  displayState,
  formatDuration,
  isInternalTool,
  prettyJson,
  toolResultText,
  withFinishFallback,
} from './timelineModel';

interface Props {
  rows: ChatTimelineRow[];
  preparingTool: { name?: string } | null;
  hasMore: boolean;
  loadingOlder: boolean;
  onLoadOlder: () => void;
}

const TOOL_SUCCESS = 'SUCCEEDED';
const TOOL_FAILED = 'FAILED';
const RUN_COMPLETED = 'COMPLETED';
const RUN_FAILED = 'FAILED';
const RUN_CANCELLED = 'CANCELLED';

export function ChatTimeline({
  rows,
  preparingTool,
  hasMore,
  loadingOlder,
  onLoadOlder,
}: Props) {
  const intl = useIntl();
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const preparedRows = useMemo(() => withFinishFallback(rows), [rows]);
  const visibleRows = useMemo(
    () => preparedRows.filter((row) => !isInternalTool(row)),
    [preparedRows],
  );

  return (
    <div className={styles.insightChatTimeline}>
      {hasMore ? (
        <div className={styles.insightLoadOlder}>
          <Button
            type="link"
            size="small"
            loading={loadingOlder}
            onClick={onLoadOlder}
          >
            {t('pages.chat.timeline.loadOlder')}
          </Button>
        </div>
      ) : null}
      {visibleRows.map((row) => (
        <TimelineRow key={row.seq} row={row} preparingTool={preparingTool} />
      ))}
    </div>
  );
}

function TimelineRow({
  row,
  preparingTool,
}: {
  row: ChatTimelineRow;
  preparingTool: { name?: string } | null;
}) {
  const intl = useIntl();
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  if (row.kind === 'user') {
    return (
      <div className={`${styles.insightRow} ${styles.insightUserRow}`}>
        <div className={styles.insightUserBubble}>
          {row.content?.text ?? row.title}
        </div>
      </div>
    );
  }
  if (row.kind === 'assistant') {
    return <AssistantRow row={row} preparingTool={preparingTool} />;
  }
  if (row.kind === 'tool') {
    return <ToolRow row={row} />;
  }
  if (row.kind === 'run_status') {
    const state = displayState(row);
    const failed = state === RUN_FAILED || state === 'TOOL_FAILED';
    const duration = formatDuration(row.content?.durationMs);
    const text = row.content?.text || row.title || state;
    return (
      <Divider plain className={styles.insightRunDivider}>
        {state === 'RUNNING' ? (
          <LoadingOutlined spin />
        ) : failed ? (
          <CloseCircleOutlined style={{ color: '#ff4d4f' }} />
        ) : state === RUN_CANCELLED ? (
          <ClockCircleOutlined />
        ) : (
          <CheckCircleOutlined style={{ color: '#52c41a' }} />
        )}{' '}
        {text}
        {duration ? ` · ${duration}` : ''}
        {row.content?.modelName ? ` · ${row.content.modelName}` : ''}
      </Divider>
    );
  }
  if (row.kind === 'clarification') {
    return (
      <div className={styles.insightRow}>
        <div className={styles.insightClarification}>
          <Typography.Text strong>
            {t('pages.chat.timeline.clarification')}
          </Typography.Text>
          <div>{row.content?.text ?? row.title}</div>
        </div>
      </div>
    );
  }
  if (row.kind === 'compaction') {
    const state = displayState(row);
    return (
      <Divider plain className={styles.insightRunDivider}>
        {state === 'RUNNING' ? <LoadingOutlined spin /> : null}{' '}
        {row.title || t('pages.chat.timeline.compaction')}
      </Divider>
    );
  }
  return (
    <div className={styles.insightRow}>
      <Typography.Text type="secondary">
        {row.content?.text ?? row.title ?? row.kind}
      </Typography.Text>
    </div>
  );
}

function AssistantRow({
  row,
  preparingTool,
}: {
  row: ChatTimelineRow;
  preparingTool: { name?: string } | null;
}) {
  const intl = useIntl();
  const content = row.content ?? {};
  const thinking =
    typeof content.thinking === 'string' ? content.thinking.trim() : '';
  const reply = typeof content.reply === 'string' ? content.reply.trim() : '';
  const state = displayState(row);
  const running = state === 'RUNNING' || state === 'PENDING';
  const failed = state === RUN_FAILED || state === 'TOOL_FAILED';
  const [thinkingOpen, setThinkingOpen] = useState(
    Boolean(running && !reply && thinking),
  );
  const thinkingToggledRef = useRef(false);
  // Collapse the live thinking block once the answer starts streaming or the
  // step reaches a terminal state, unless the user expanded it manually. The
  // timeline may also emit the reply as a separate row, so the state check is
  // required in addition to the reply text.
  useEffect(() => {
    if (thinkingToggledRef.current) return;
    if (reply || !running) setThinkingOpen(false);
  }, [reply, running]);
  const toggleThinking = () => {
    thinkingToggledRef.current = true;
    setThinkingOpen((value) => !value);
  };
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const seconds =
    content.durationMs != null && Number(content.durationMs) > 0
      ? Math.max(1, Math.round(Number(content.durationMs) / 1000))
      : null;

  return (
    <div className={`${styles.insightRow} ${styles.insightAssistantRow}`}>
      {thinking ? (
        <div>
          <button
            type="button"
            className={styles.insightThinkingToggle}
            onClick={toggleThinking}
          >
            {running && !reply
              ? t('pages.chat.timeline.thinking')
              : seconds
                ? t('pages.chat.timeline.thoughtFor', { seconds })
                : t('pages.chat.timeline.thought')}
            {thinkingOpen ? <DownOutlined /> : <RightOutlined />}
          </button>
          {thinkingOpen ? (
            <pre className={styles.insightThinkingBox}>{thinking}</pre>
          ) : null}
        </div>
      ) : null}
      {reply ? (
        <div className={styles.insightAssistantReply}>
          <Markdown>{reply}</Markdown>
        </div>
      ) : running ? (
        <div className={styles.insightWaiting}>
          <LoadingOutlined spin /> {t('pages.chat.timeline.waiting')}
          {preparingTool?.name
            ? ` · ${t('pages.chat.timeline.preparingTool', {
                name: preparingTool.name,
              })}`
            : ''}
        </div>
      ) : null}
      {failed ? (
        <Typography.Text type="danger">
          {content.text || t('pages.chat.timeline.failed')}
        </Typography.Text>
      ) : null}
    </div>
  );
}

function ToolRow({ row }: { row: ChatTimelineRow }) {
  const intl = useIntl();
  const content = row.content ?? {};
  const state = displayState(row);
  const failed = state === TOOL_FAILED;
  const running = state === 'RUNNING' || state === 'PENDING';
  const [open, setOpen] = useState(false);
  const name =
    content.displayName ||
    content.displayNameCn ||
    content.toolName ||
    row.title;
  const duration = formatDuration(
    content.meta?.durationMs ?? content.durationMs,
  );
  const args = prettyJson(content.args ?? content.argumentsJson);
  const result = toolResultText(content.artifact);
  const t = (id: string) => intl.formatMessage({ id });

  return (
    <div className={styles.insightRow}>
      <div
        className={`${styles.insightToolCard} ${failed ? styles.insightToolFailed : ''}`}
      >
        <button
          type="button"
          className={styles.insightToolHead}
          onClick={() => setOpen((v) => !v)}
        >
          <ToolOutlined />
          <span className={styles.insightToolName}>{name}</span>
          {running ? (
            <LoadingOutlined spin style={{ fontSize: 12 }} />
          ) : failed ? (
            <CloseCircleOutlined style={{ color: '#ff4d4f', fontSize: 12 }} />
          ) : (
            <CheckCircleOutlined style={{ color: '#52c41a', fontSize: 12 }} />
          )}
          {duration ? (
            <span className={styles.insightToolMeta}>{duration}</span>
          ) : null}
          {open ? <DownOutlined /> : <RightOutlined />}
        </button>
        {open ? (
          <div className={styles.insightToolBody}>
            {args ? (
              <Space orientation="vertical" size={2} style={{ width: '100%' }}>
                <Typography.Text type="secondary">
                  {t('pages.chat.timeline.arguments')}
                </Typography.Text>
                <pre className={styles.insightToolJson}>{args}</pre>
              </Space>
            ) : null}
            {result ? (
              <Space orientation="vertical" size={2} style={{ width: '100%' }}>
                <Typography.Text type="secondary">
                  {t('pages.chat.timeline.result')}
                </Typography.Text>
                <pre className={styles.insightToolJson}>{result}</pre>
              </Space>
            ) : null}
            {!args && !result ? (
              <Typography.Text type="secondary">
                {t('pages.chat.timeline.noToolDetail')}
              </Typography.Text>
            ) : null}
          </div>
        ) : null}
        {failed && content.meta?.error ? (
          <div className={styles.insightToolError}>{content.meta.error}</div>
        ) : null}
      </div>
    </div>
  );
}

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
import {
  Button,
  Checkbox,
  Divider,
  Input,
  Radio,
  Space,
  Tag,
  Typography,
} from 'antd';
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
  onRespondClarification?: (input: {
    runId?: number | null;
    clarificationId: string;
    response: string;
  }) => Promise<void>;
}

const TOOL_SUCCESS = 'SUCCEEDED';
const TOOL_FAILED = 'FAILED';
const RUN_COMPLETED = 'COMPLETED';
const RUN_FAILED = 'FAILED';
const RUN_CANCELLED = 'CANCELLED';
const RUN_WAITING = 'WAITING';
const RUN_AWAITING_USER = 'AWAITING_USER';

export function ChatTimeline({
  rows,
  preparingTool,
  hasMore,
  loadingOlder,
  onLoadOlder,
  onRespondClarification,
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
        <TimelineRow
          key={row.seq}
          row={row}
          preparingTool={preparingTool}
          onRespondClarification={onRespondClarification}
        />
      ))}
    </div>
  );
}

function TimelineRow({
  row,
  preparingTool,
  onRespondClarification,
}: {
  row: ChatTimelineRow;
  preparingTool: { name?: string } | null;
  onRespondClarification?: Props['onRespondClarification'];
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
    const paused =
      state === RUN_CANCELLED ||
      state === RUN_WAITING ||
      state === RUN_AWAITING_USER;
    const duration = formatDuration(row.content?.durationMs);
    const defaultText =
      state === RUN_AWAITING_USER
        ? t('pages.chat.run.awaitingUser')
        : state === RUN_WAITING
          ? t('pages.chat.run.waiting')
          : state === RUN_CANCELLED
            ? t('pages.chat.run.cancelled')
            : state === RUN_FAILED
              ? t('pages.chat.run.failed')
              : state;
    const text = row.content?.text || row.title || defaultText;
    return (
      <Divider plain className={styles.insightRunDivider}>
        {state === 'RUNNING' ? (
          <LoadingOutlined spin />
        ) : failed ? (
          <CloseCircleOutlined style={{ color: '#ff4d4f' }} />
        ) : paused ? (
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
    return <ClarificationRow row={row} onRespond={onRespondClarification} />;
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

function parseOptions(raw: unknown): Array<{ label: string; value: string }> {
  if (!raw) return [];
  let parsed: unknown = raw;
  if (typeof raw === 'string') {
    try {
      parsed = JSON.parse(raw);
    } catch {
      return [];
    }
  }
  if (!Array.isArray(parsed)) return [];
  return parsed
    .map((item: any) => {
      if (typeof item === 'string') return { label: item, value: item };
      const value = String(item?.value ?? item?.label ?? '');
      return { label: String(item?.label ?? value), value };
    })
    .filter((item) => item.value);
}

function ClarificationRow({
  row,
  onRespond,
}: {
  row: ChatTimelineRow;
  onRespond?: Props['onRespondClarification'];
}) {
  const intl = useIntl();
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const content = row.content ?? {};
  const clarificationId = String(content.clarificationId ?? '').trim();
  const runId = Number(row.runId);
  const title =
    String(content.title ?? row.title ?? '').trim() ||
    t('pages.chat.timeline.clarification');
  const description = String(content.description ?? content.text ?? '').trim();
  const type = String(content.type ?? 'input');
  const multiple = Boolean(content.multiple);
  const options = parseOptions(content.options);
  const state = displayState(row).toUpperCase();
  const pending = state === 'PENDING';
  const cancelled = state === 'CANCELLED';
  const initialResponse = String(content.response ?? '').trim();
  const [selected, setSelected] = useState<string[]>([]);
  const [text, setText] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [answered, setAnswered] = useState(initialResponse || null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (initialResponse) setAnswered(initialResponse);
  }, [initialResponse]);

  const submit = async () => {
    const parts: string[] = [];
    if (type === 'choice' || type === 'confirm') {
      if (selected.length) parts.push(selected.join(', '));
    }
    const freeText = text.trim();
    if (freeText) parts.push(freeText);
    const composed = parts.join('; ');
    if (!composed) {
      setError(t('pages.chat.clarification.required'));
      return;
    }
    if (
      !onRespond ||
      !clarificationId ||
      !Number.isFinite(runId) ||
      runId <= 0
    ) {
      setError(t('pages.chat.clarification.failed'));
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      await onRespond({ runId, clarificationId, response: composed });
      setAnswered(composed);
    } catch {
      setError(t('pages.chat.clarification.failed'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className={styles.insightRow}>
      <div className={styles.insightClarificationCard}>
        <div className={styles.insightClarificationHead}>
          <Typography.Text strong>{title}</Typography.Text>
          {answered || !pending ? (
            cancelled ? (
              <Tag>{t('pages.chat.clarification.cancelled')}</Tag>
            ) : (
              <Tag color="green">{t('pages.chat.clarification.answered')}</Tag>
            )
          ) : (
            <Tag color="gold">{t('pages.chat.clarification.pending')}</Tag>
          )}
        </div>
        {description ? (
          <div className={styles.insightClarificationDesc}>{description}</div>
        ) : null}
        {answered ? (
          <div className={styles.insightClarificationAnswer}>
            {t('pages.chat.clarification.response')}：{answered}
          </div>
        ) : pending ? (
          <>
            {type === 'confirm' ? (
              <Radio.Group
                value={selected[0]}
                onChange={(event) => setSelected([event.target.value])}
              >
                <Space direction="vertical" size={4}>
                  <Radio value="confirmed">
                    {t('pages.chat.clarification.confirm')}
                  </Radio>
                  <Radio value="cancelled">
                    {t('pages.chat.clarification.cancelOption')}
                  </Radio>
                </Space>
              </Radio.Group>
            ) : null}
            {type === 'choice' && options.length ? (
              multiple ? (
                <Checkbox.Group
                  value={selected}
                  options={options}
                  onChange={(values) => setSelected(values.map(String))}
                />
              ) : (
                <Radio.Group
                  value={selected[0]}
                  options={options}
                  onChange={(event) => setSelected([event.target.value])}
                />
              )
            ) : null}
            <Input.TextArea
              value={text}
              autoSize={{ minRows: 2, maxRows: 4 }}
              placeholder={
                type === 'input'
                  ? t('pages.chat.clarification.placeholder')
                  : t('pages.chat.clarification.optional')
              }
              onChange={(event) => setText(event.target.value)}
            />
            {error ? (
              <div className={styles.insightClarificationError}>{error}</div>
            ) : null}
            <div className={styles.insightClarificationActions}>
              <Button
                type="primary"
                size="small"
                loading={submitting}
                onClick={() => void submit()}
              >
                {t('pages.chat.clarification.submit')}
              </Button>
            </div>
          </>
        ) : null}
      </div>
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

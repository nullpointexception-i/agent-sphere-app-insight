import { useIntl } from '@umijs/max';
import { Alert, Button, Card, Modal, Space, Spin, Tag, Typography } from 'antd';
import type { ReportItem, ReportReview } from '@/services/insight';

interface Props {
  open: boolean;
  report?: ReportItem | null;
  review?: ReportReview;
  loading: boolean;
  busy: boolean;
  error?: string;
  onClose: () => void;
  onAction: (status: 'REVIEWED' | 'PUBLISHED') => void;
}

const DECISION_KEYS: Record<ReportReview['decision'], string> = {
  READY: 'ready',
  DRAFT_ONLY: 'draftOnly',
  PROCESSING: 'processing',
  BLOCKED: 'blocked',
};

const STATUS_KEYS: Record<string, string> = {
  VERIFIED: 'verified',
  MISSING_INPUT: 'missingInput',
  FAILED: 'failed',
  PENDING: 'pending',
};

const REASON_KEYS: Record<string, string> = {
  MISSING_REQUIRED_FACT: 'missingRequiredFact',
  CHAPTER_IN_PROGRESS: 'chapterInProgress',
  CHAPTER_FAILED: 'chapterFailed',
  CITATION_INVALID: 'citationInvalid',
  NO_VALID_FACT: 'noValidFact',
  NO_PERSPECTIVE: 'noPerspective',
  NO_CHAPTERS: 'noChapters',
  PERIOD_CONFLICT: 'periodConflict',
  SNAPSHOT_CONFLICT: 'snapshotConflict',
  REPORT_NOT_GENERATED: 'reportNotGenerated',
  REVIEW_STATE_INVALID: 'reviewStateInvalid',
  INVALID_CHAPTER_STATUS: 'invalidChapterStatus',
};

const REMEDIATION_KEYS: Record<string, string> = {
  CALCULATE_OR_SELECT_REQUIRED_FACTS: 'calculateOrSelectRequiredFacts',
  RETRY_FAILED_CHAPTER: 'retryFailedChapter',
  WAIT_FOR_GENERATION: 'waitForGeneration',
  REGENERATE_REPORT: 'regenerateReport',
};

function decisionColor(decision: ReportReview['decision']) {
  if (decision === 'READY') return 'success';
  if (decision === 'PROCESSING') return 'processing';
  if (decision === 'BLOCKED') return 'error';
  return 'warning';
}

export function ReportReviewPanel({
  open,
  report,
  review,
  loading,
  busy,
  error,
  onClose,
  onAction,
}: Props) {
  const intl = useIntl();
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const reviewReason = (reason: string) => {
    if (reason.startsWith('MISSING_INPUT:')) {
      return t('pages.reports.reviewCheck.reason.missingInput');
    }
    const key = REASON_KEYS[reason];
    return key
      ? t(`pages.reports.reviewCheck.reason.${key}`)
      : t('pages.reports.reviewCheck.reason.unknown');
  };

  return (
    <Modal
      open={open}
      title={t('pages.reports.reviewCheck.title')}
      footer={null}
      width={720}
      onCancel={onClose}
    >
      {report ? (
        <Typography.Paragraph type="secondary">
          {t('pages.reports.reviewCheck.report', {
            period: report.period,
            id: report.id,
          })}
        </Typography.Paragraph>
      ) : null}
      {loading ? <Spin /> : null}
      {error ? <Alert type="error" showIcon title={t(error)} /> : null}
      {review ? (
        <Space orientation="vertical" style={{ width: '100%' }}>
          <Space wrap>
            <Typography.Text strong>
              {t('pages.reports.reviewCheck.decision')}
            </Typography.Text>
            <Tag color={decisionColor(review.decision)}>
              {t(
                `pages.reports.reviewCheck.decision.${DECISION_KEYS[review.decision]}`,
              )}
            </Tag>
            <Typography.Text type="secondary">
              {t('pages.reports.reviewCheck.validFacts', {
                value: review.hasValidFacts
                  ? t('pages.reports.reviewCheck.yes')
                  : t('pages.reports.reviewCheck.no'),
              })}
            </Typography.Text>
          </Space>
          {review.blockingReasons.length > 0 ? (
            <Alert
              type="warning"
              showIcon
              title={t('pages.reports.reviewCheck.blocked')}
              description={
                <ul>
                  {review.blockingReasons.map((reason) => (
                    <li key={reason}>
                      {reviewReason(reason)}{' '}
                      <Typography.Text code>{reason}</Typography.Text>
                    </li>
                  ))}
                </ul>
              }
            />
          ) : null}
          <Typography.Text strong>
            {t('pages.reports.reviewCheck.chapters')}
          </Typography.Text>
          {review.chapters.map((chapter) => (
            <Card
              key={chapter.section}
              size="small"
              title={t(`pages.reports.section.${chapter.section}`)}
            >
              <Space orientation="vertical" size="small">
                <Tag>
                  {t(
                    `pages.reports.reviewCheck.status.${STATUS_KEYS[chapter.status] ?? 'unknown'}`,
                  )}
                </Tag>
                {chapter.missingMetricCodes.length > 0 ? (
                  <Typography.Text type="warning">
                    {t('pages.reports.reviewCheck.missing', {
                      metrics: chapter.missingMetricCodes.join(', '),
                    })}
                  </Typography.Text>
                ) : null}
                {chapter.reason ? (
                  <Typography.Text type="secondary">
                    {t('pages.reports.reviewCheck.reasonLabel', {
                      reason: reviewReason(chapter.reason),
                    })}
                  </Typography.Text>
                ) : null}
                {chapter.remediation ? (
                  <Typography.Text type="secondary">
                    {t('pages.reports.reviewCheck.remediation', {
                      action: t(
                        `pages.reports.reviewCheck.remediation.${REMEDIATION_KEYS[chapter.remediation] ?? 'unknown'}`,
                      ),
                    })}
                  </Typography.Text>
                ) : null}
              </Space>
            </Card>
          ))}
          <Space>
            {review.canSubmitReview ? (
              <Button
                type="primary"
                loading={busy}
                onClick={() => onAction('REVIEWED')}
              >
                {t('pages.reports.reviewSubmit')}
              </Button>
            ) : null}
            {review.canPublish ? (
              <Button
                type="primary"
                loading={busy}
                onClick={() => onAction('PUBLISHED')}
              >
                {t('pages.reports.reviewPublish')}
              </Button>
            ) : null}
          </Space>
        </Space>
      ) : null}
    </Modal>
  );
}

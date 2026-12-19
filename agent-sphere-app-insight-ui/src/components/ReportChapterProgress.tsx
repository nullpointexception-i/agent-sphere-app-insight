import { useIntl } from '@umijs/max';
import { Button, Card, Space, Tag, Typography } from 'antd';
import {
  chapterError,
  chaptersOf,
  type ReportChapterSnapshot,
} from '@/hooks/useMonthlyReport';
import type { ReportItem } from '@/services/insight';

interface Props {
  report: ReportItem;
  busy?: boolean;
  onRetry?: (sections: string[]) => void;
}

const STATUS_COLORS: Record<string, string> = {
  PENDING: 'default',
  PROCESSING: 'processing',
  VERIFIED: 'success',
  MISSING_INPUT: 'warning',
  FAILED: 'error',
};

function sectionsOf(report: ReportItem) {
  try {
    const body = JSON.parse(report.jsonBody ?? '') as { sections?: unknown };
    if (Array.isArray(body.sections)) {
      return body.sections.filter(
        (section): section is string => typeof section === 'string',
      );
    }
  } catch {
    // Fall back to the response metadata for a legacy snapshot.
  }
  return report.sections ?? [];
}

function statusLabel(
  intl: ReturnType<typeof useIntl>,
  chapter: ReportChapterSnapshot,
) {
  return intl.formatMessage({
    id: `pages.reports.monthly.chapterStatus.${chapter.status}`,
  });
}

export function ReportChapterProgress({ report, busy, onRetry }: Props) {
  const intl = useIntl();
  const chapters = chaptersOf(report);
  const sections = sectionsOf(report);
  if (!chapters.length) return null;
  return (
    <Card
      size="small"
      title={intl.formatMessage({
        id: 'pages.reports.monthly.chapterProgress',
      })}
    >
      <Space orientation="vertical" style={{ width: '100%' }}>
        {chapters.map((chapter, index) => {
          const section = sections[index];
          const title = section
            ? intl.formatMessage({ id: `pages.reports.section.${section}` })
            : intl.formatMessage(
                { id: 'pages.reports.monthly.chapterNumber' },
                { number: index + 1 },
              );
          return (
            <Space key={`${section ?? index}-${chapter.status}`} wrap>
              <Typography.Text>{title}</Typography.Text>
              <Tag color={STATUS_COLORS[chapter.status] ?? 'default'}>
                {statusLabel(intl, chapter)}
              </Tag>
              {chapter.status === 'FAILED' && chapter.error && index > 0 ? (
                <Typography.Text type="danger">
                  {intl.formatMessage({ id: chapterError(chapter.error) })}
                </Typography.Text>
              ) : null}
              {chapter.status === 'FAILED' && section && onRetry ? (
                <Button
                  type="link"
                  size="small"
                  loading={busy}
                  disabled={busy}
                  onClick={() => onRetry([section])}
                >
                  {intl.formatMessage({
                    id: 'pages.reports.monthly.retryChapter',
                  })}
                </Button>
              ) : null}
            </Space>
          );
        })}
      </Space>
    </Card>
  );
}

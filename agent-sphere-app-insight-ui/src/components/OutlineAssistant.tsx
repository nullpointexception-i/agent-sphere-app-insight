import { useIntl } from '@umijs/max';
import { Alert, Button, Input, Space, Typography } from 'antd';
import { RankingSummary } from '@/components/RankingEditor';
import {
  type AssistantProps,
  useOutlineSuggestion,
} from '@/hooks/useOutlineSuggestion';
import { sameCostRules } from '@/services/costRanking';
import { sameExpenseRules } from '@/services/expenseRanking';
import type {
  OutlineDraft,
  OutlinePreview,
} from '@/services/outlineSuggestion';
import { sameRules } from '@/services/salesRanking';

const MAX_INSTRUCTION = 500;

export function OutlineAssistant(props: AssistantProps) {
  const intl = useIntl();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.reports.assistant.${key}` });
  const {
    instruction,
    edit,
    suggest,
    canSuggest,
    preview,
    pending,
    error,
    apply,
    cancel,
  } = useOutlineSuggestion(props);
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Typography.Text strong>{t('title')}</Typography.Text>
      <Space wrap>
        <Input
          aria-label={t('instruction')}
          placeholder={t('example')}
          maxLength={MAX_INSTRUCTION}
          style={{ width: 'min(490px, 75vw)' }}
          value={instruction}
          onChange={(event) => edit(event.target.value)}
        />
        <Button
          onClick={suggest}
          disabled={!canSuggest}
          loading={pending && !preview}
        >
          {t('preview')}
        </Button>
        {(pending || preview) && (
          <Button onClick={cancel}>{t('cancel')}</Button>
        )}
      </Space>
      <Typography.Text type="secondary">{t('hint')}</Typography.Text>
      {error && <Alert type="warning" title={t(error)} />}
      {preview && (
        <section aria-label={t('changes')}>
          <OutlineChanges preview={preview} />
          <Button type="primary" loading={pending} onClick={apply}>
            {t('apply')}
          </Button>
        </section>
      )}
    </Space>
  );
}

function OutlineChanges({ preview }: { preview: OutlinePreview }) {
  const intl = useIntl();
  const { before, after, period, datasetVersionId } = preview;
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.reports.assistant.${key}` });
  const chapter = (draft: OutlineDraft, code: string) => {
    const index = draft.sections.indexOf(code);
    if (index < 0) return t('none');
    return intl.formatMessage(
      { id: 'pages.reports.assistant.chapter' },
      {
        position: index + 1,
        title:
          draft.sectionTitles[code] ??
          intl.formatMessage({ id: `pages.reports.section.${code}` }),
      },
    );
  };
  const sections = [...new Set([...before.sections, ...after.sections])];
  const ranks = Math.max(
    before.salesRankings.length,
    after.salesRankings.length,
  );
  const costRanks = Math.max(
    before.costRankings?.length ?? 0,
    after.costRankings?.length ?? 0,
  );
  const expenseRanks = Math.max(
    before.expenseRankings?.length ?? 0,
    after.expenseRankings?.length ?? 0,
  );
  return (
    <>
      <Typography.Text strong>
        {intl.formatMessage(
          { id: 'pages.reports.assistant.summary' },
          {
            period,
            version: datasetVersionId,
            before: before.sections.length,
            after: after.sections.length,
          },
        )}
      </Typography.Text>
      <ul>
        {sections.map((code) => {
          const from = chapter(before, code);
          const to = chapter(after, code);
          return from === to ? null : (
            <li key={code}>
              <span>{from}</span> → <span>{to}</span>
            </li>
          );
        })}
        {Array.from({ length: ranks }, (_, i) => {
          const from = before.salesRankings[i];
          const to = after.salesRankings[i];
          if (from && to && sameRules([from], [to])) return null;
          return (
            <li
              key={`${from?.metricCode}:${from?.dimension}→${to?.metricCode}:${to?.dimension}`}
            >
              {from ? (
                <RankingSummary rule={from} period={period} />
              ) : (
                t('none')
              )}{' '}
              → {to ? <RankingSummary rule={to} period={period} /> : t('none')}
            </li>
          );
        })}
        {Array.from({ length: costRanks }, (_, i) => {
          const from = before.costRankings?.[i];
          const to = after.costRankings?.[i];
          if (from && to && sameCostRules([from], [to])) return null;
          return (
            <li
              key={`cost-${from?.metricCode}:${from?.dimension}:${from?.limit}->${to?.metricCode}:${to?.dimension}:${to?.limit}`}
            >
              {from ? (
                <RankingSummary rule={from} period={period} />
              ) : (
                t('none')
              )}{' '}
              → {to ? <RankingSummary rule={to} period={period} /> : t('none')}
            </li>
          );
        })}
        {Array.from({ length: expenseRanks }, (_, i) => {
          const from = before.expenseRankings?.[i];
          const to = after.expenseRankings?.[i];
          if (from && to && sameExpenseRules([from], [to])) return null;
          return (
            <li
              key={`expense-${from?.metricCode}:${from?.dimension}:${from?.limit}->${to?.metricCode}:${to?.dimension}:${to?.limit}`}
            >
              {from ? (
                <RankingSummary rule={from} period={period} />
              ) : (
                t('none')
              )}{' '}
              → {to ? <RankingSummary rule={to} period={period} /> : t('none')}
            </li>
          );
        })}
      </ul>
    </>
  );
}

import { useIntl } from '@umijs/max';
import { Button, Card, Input, Space, Tabs } from 'antd';
import { useMemo, useState } from 'react';
import type { ReportChapter, ReportMeta } from '@/services/reportApi';
import { parseSnapshot } from '@/services/reportApi';
import {
  ChapterEvidenceEnterprise,
  ChapterFollowupEnterprise,
  ChapterMeasuresEnterprise,
} from './ChapterEnterpriseOperations';
import { ChapterFollowup, ChapterMeasures } from './ChapterMeasuresFollowup';
import { ChapterProfitRevenue } from './ChapterProfitRevenue';
import { ChapterSectorBusiness } from './ChapterSectorBusiness';
import { ChapterSectorReview } from './ChapterSectorReview';
import { ChapterSpecialty } from './ChapterSpecialty';
import type { ChapterProps } from './ChapterStandard';
import {
  ChapterEvidence,
  ChapterObjects,
  ChapterOverview,
  ChapterTargets,
} from './ChapterStandard';
import { ChapterTargetsEnterprise } from './ChapterTargetsEnterprise';
import { ReportDrillModal } from './ReportDrillModal';
import styles from './ReportView.module.css';
import {
  normalizeEnterpriseEvidenceChapter,
  normalizeEnterpriseFollowupChapter,
  normalizeEnterpriseMeasuresChapter,
} from './reportEnterpriseOps';
import { normalizeEnterpriseProfitChapter } from './reportProfit';
import {
  isSectorBusinessChapter,
  isSectorReviewChapter,
  normalizeSectorBusinessChapter,
  normalizeSectorReviewChapter,
} from './reportSectorBusiness';
import { normalizeEnterpriseTargetChapter } from './reportTarget';

interface Edits {
  headline?: string;
  analysis?: string;
  recommendation?: string;
}

/**
 * In-app report view: antd6 chapter template components over the frozen snapshot.
 * Narrative edits are session-only and enabled from the edit button; export is browser
 * print of the stacked print copy (ADR 0007).
 */
export function ReportView({
  meta,
  token,
}: {
  meta: ReportMeta;
  token: string;
}) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const snapshot = useMemo(() => parseSnapshot(meta.jsonBody), [meta.jsonBody]);
  const [edits, setEdits] = useState<Record<string, Edits>>({});
  const [pageEdits, setPageEdits] = useState<
    Record<string, Record<string, string>>
  >({});
  const [signature, setSignature] = useState('');
  const [drillSheet, setDrillSheet] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);

  const onEdit = (code: string, field: keyof Edits, next: string) =>
    setEdits((current) => ({
      ...current,
      [code]: { ...current[code], [field]: next },
    }));

  const onPageEdit = (code: string, pageKey: string, next: string) =>
    setPageEdits((current) => ({
      ...current,
      [code]: { ...current[code], [pageKey]: next },
    }));

  const chapterProps = (
    chapter: ReportChapter,
    editable = editing,
  ): ChapterProps => {
    let normalized = chapter;
    const genericDepartment = !['dept_D00', 'dept_D01', 'dept_D06'].includes(
      snapshot.perspective,
    );
    if (genericDepartment && chapter.componentKey === 'dept-1') {
      normalized = { ...chapter, title: t('chapter.genericOverview') };
    } else if (genericDepartment && chapter.componentKey === 'dept-4') {
      normalized = { ...chapter, title: t('chapter.genericEvidence') };
    }
    if (
      snapshot.perspective === 'dept_D00' &&
      chapter.componentKey === 'dept-2'
    ) {
      normalized = normalizeEnterpriseProfitChapter(chapter, (key, values) =>
        t(key, values),
      );
    } else if (
      snapshot.perspective === 'dept_D00' &&
      chapter.componentKey === 'dept-3'
    ) {
      normalized = normalizeEnterpriseTargetChapter(
        chapter,
        snapshot.chapters.find((item) => item.componentKey === 'dept-1'),
        snapshot.metrics,
        (key, values) => t(key, values),
      );
    } else if (
      snapshot.perspective === 'dept_D00' &&
      chapter.componentKey === 'dept-4'
    ) {
      normalized = normalizeEnterpriseEvidenceChapter(
        chapter,
        snapshot.chapters.find((item) => item.componentKey === 'dept-1'),
        (key, values) => t(key, values),
      );
    } else if (
      snapshot.perspective === 'dept_D00' &&
      chapter.componentKey === 'dept-5'
    ) {
      normalized = normalizeEnterpriseMeasuresChapter(chapter, (key, values) =>
        t(key, values),
      );
    } else if (
      snapshot.perspective === 'dept_D00' &&
      chapter.componentKey === 'dept-6'
    ) {
      normalized = normalizeEnterpriseFollowupChapter(chapter, (key, values) =>
        t(key, values),
      );
    } else if (isSectorReviewChapter(chapter.componentKey)) {
      normalized = normalizeSectorReviewChapter(
        chapter,
        snapshot.perspective,
        snapshot.period,
        (key, values) => t(key, values),
      );
    } else if (isSectorBusinessChapter(chapter.componentKey)) {
      normalized = normalizeSectorBusinessChapter(chapter, (key, values) =>
        t(key, values),
      );
    }
    return {
      chapter: normalized,
      period: snapshot.period,
      editable,
      headline: edits[chapter.code]?.headline ?? normalized.headline ?? '',
      analysis: edits[chapter.code]?.analysis ?? normalized.analysis ?? '',
      recommendation:
        edits[chapter.code]?.recommendation ?? normalized.recommendation ?? '',
      onEdit: (field, next) => onEdit(chapter.code, field, next),
      onDrill: (sheet) => setDrillSheet(sheet),
      pageEdits: pageEdits[chapter.code] ?? {},
      onPageEdit: (pageKey, next) => onPageEdit(chapter.code, pageKey, next),
    };
  };

  const renderChapter = (chapter: ReportChapter, editable = editing) => {
    const props = chapterProps(chapter, editable);
    if (isSectorReviewChapter(chapter.componentKey)) {
      return <ChapterSectorReview {...props} />;
    }
    if (isSectorBusinessChapter(chapter.componentKey)) {
      return <ChapterSectorBusiness {...props} />;
    }
    if (
      chapter.componentKey.startsWith('sales-') ||
      chapter.componentKey.startsWith('mfg-') ||
      chapter.componentKey.startsWith('sector-')
    ) {
      return <ChapterSpecialty {...props} />;
    }
    switch (chapter.componentKey) {
      case 'dept-2':
        return snapshot.perspective === 'dept_D00' ? (
          <ChapterProfitRevenue {...props} />
        ) : (
          <ChapterObjects {...props} />
        );
      case 'dept-3':
        return snapshot.perspective === 'dept_D00' ? (
          <ChapterTargetsEnterprise {...props} />
        ) : (
          <ChapterTargets {...props} />
        );
      case 'dept-4':
        return snapshot.perspective === 'dept_D00' ? (
          <ChapterEvidenceEnterprise {...props} />
        ) : (
          <ChapterEvidence {...props} />
        );
      case 'dept-5':
        return snapshot.perspective === 'dept_D00' ? (
          <ChapterMeasuresEnterprise {...props} />
        ) : (
          <ChapterMeasures {...props} />
        );
      case 'dept-6':
        return snapshot.perspective === 'dept_D00' ? (
          <ChapterFollowupEnterprise {...props} />
        ) : (
          <ChapterFollowup {...props} />
        );
      default:
        return <ChapterOverview {...props} />;
    }
  };

  const renderCover = () => (
    <div className={styles['insight-report-cover']}>
      <strong className={styles['insight-cover-title-value']}>
        {snapshot.perspectiveName}-{t('title')}
      </strong>
      <span
        className={`${styles['insight-cover-value']} ${styles['insight-cover-date-value']}`}
      >
        {snapshot.period}
      </span>
      <span
        className={`${styles['insight-cover-value']} ${styles['insight-cover-prepared-value']}`}
      >
        {t('coverByValue', { name: meta.createdByName || '—' })}
      </span>
      {signature.trim() ? (
        <span
          className={`${styles['insight-cover-value']} ${styles['insight-cover-reporter-value']}`}
        >
          {t('signatureValue', { name: signature.trim() })}
        </span>
      ) : null}
    </div>
  );

  return (
    <Card
      className={styles['insight-report-root']}
      data-insight-report-print-root=""
      title={t('title')}
      extra={
        <Space className={styles['insight-report-no-print']}>
          <Input
            size="small"
            className={styles['insight-report-signature-input']}
            placeholder={t('signaturePlaceholder')}
            value={signature}
            onChange={(event) => setSignature(event.target.value)}
          />
          <Button
            size="small"
            aria-pressed={editing}
            onClick={() => setEditing((current) => !current)}
          >
            {t(editing ? 'finishEdit' : 'edit')}
          </Button>
          <Button size="small" type="primary" onClick={() => window.print()}>
            {t('print')}
          </Button>
        </Space>
      }
    >
      <div
        className={`${styles['insight-report-screen']} ${
          editing ? styles['insight-report-editing'] : ''
        }`}
      >
        {renderCover()}
        <Tabs
          className={styles['insight-report-tabs']}
          items={snapshot.chapters.map((chapter) => ({
            key: chapter.code,
            label: chapter.shortTitle || chapter.title,
            forceRender: true,
            children: renderChapter(chapter),
          }))}
        />
      </div>
      <div className={styles['insight-report-print-only']}>
        {renderCover()}
        {snapshot.chapters.map((chapter) => (
          <div key={chapter.code} className={styles['insight-report-chapter']}>
            {renderChapter(chapter, false)}
          </div>
        ))}
      </div>
      <ReportDrillModal
        reportId={meta.id}
        sheet={drillSheet}
        period={snapshot.period}
        token={token}
        onClose={() => setDrillSheet(null)}
      />
    </Card>
  );
}

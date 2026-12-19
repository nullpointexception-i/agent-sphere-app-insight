/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    formatMessage: ({ id }, values = {}) =>
      id.replace(/\{(\w+)\}/g, (_, key) => values[key] ?? `{${key}}`),
  }),
}));

import { fireEvent, render, screen } from '@testing-library/react';
import { ReportReviewPanel } from '@/components/ReportReviewPanel';

const report = { id: 23, period: '2026-11', scope: 'ALL', status: 'DRAFT' };

test('shows chapter recovery and hides review actions when the server keeps a draft-only decision', () => {
  const action = jest.fn();
  render(
    <ReportReviewPanel
      open
      report={report}
      loading={false}
      busy={false}
      review={{
        reportId: 23,
        generationStatus: 'DRAFT',
        reviewStatus: 'DRAFT',
        decision: 'DRAFT_ONLY',
        hasValidFacts: true,
        canSubmitReview: false,
        canPublish: false,
        blockingReasons: ['MISSING_REQUIRED_FACT'],
        chapters: [
          {
            section: 'BUDGET_ATTAINMENT',
            status: 'MISSING_INPUT',
            requiredMetricCodes: ['SALES_REVENUE_ATTAINMENT'],
            missingMetricCodes: ['SALES_REVENUE_ATTAINMENT'],
            reason: 'MISSING_INPUT:SALES_REVENUE_ATTAINMENT',
            remediation: 'CALCULATE_OR_SELECT_REQUIRED_FACTS',
          },
        ],
      }}
      onClose={() => undefined}
      onAction={action}
    />,
  );

  expect(screen.getByText(/reviewCheck\.decision\.draftOnly/)).toBeTruthy();
  expect(screen.getByText(/reviewCheck\.missing/)).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'pages.reports.reviewSubmit' })).toBeNull();
  expect(screen.queryByRole('button', { name: 'pages.reports.reviewPublish' })).toBeNull();
  expect(action).not.toHaveBeenCalled();
});

test('offers only the server-approved action and sends its status', () => {
  const action = jest.fn();
  render(
    <ReportReviewPanel
      open
      report={report}
      loading={false}
      busy={false}
      review={{
        reportId: 23,
        generationStatus: 'DRAFT',
        reviewStatus: 'DRAFT',
        decision: 'READY',
        hasValidFacts: true,
        canSubmitReview: true,
        canPublish: false,
        blockingReasons: [],
        chapters: [
          {
            section: 'ORDER_VALUE',
            status: 'VERIFIED',
            requiredMetricCodes: ['AOV'],
            missingMetricCodes: [],
            reason: null,
            remediation: null,
          },
        ],
      }}
      onClose={() => undefined}
      onAction={action}
    />,
  );

  fireEvent.click(screen.getByRole('button', { name: 'pages.reports.reviewSubmit' }));
  expect(action).toHaveBeenCalledWith('REVIEWED');
  expect(screen.queryByRole('button', { name: 'pages.reports.reviewPublish' })).toBeNull();
});

/** @jest-environment jsdom */

const request = jest.fn();

jest.mock('@umijs/max', () => ({
  request,
  useIntl: () => ({
    formatMessage: ({ id }: { id: string }) => id,
  }),
}));

import { fireEvent, render, screen } from '@testing-library/react';
import { ReportExportDialog } from '@/components/ReportExportDialog';
import { downloadReportHtml } from '@/services/insight';

const report = { id: 24, period: '2026-11' };

test('lets the reporter leave the one-time signature empty or submit it', () => {
  const onSubmit = jest.fn();
  render(
    <ReportExportDialog
      open
      report={report}
      busy={false}
      onCancel={() => undefined}
      onSubmit={onSubmit}
    />,
  );

  const input = screen.getByRole('textbox', {
    name: 'pages.reports.export.reporter',
  });
  fireEvent.change(input, { target: { value: '  Alice  ' } });
  fireEvent.click(
    screen.getByRole('button', { name: 'pages.reports.export.confirm' }),
  );

  expect(onSubmit).toHaveBeenCalledWith('  Alice  ');
});

test('sends a non-empty reporter only for this HTML download', async () => {
  request.mockResolvedValue(new Blob(['<p>saved</p>']));

  await downloadReportHtml('token', report.id, '  Alice  ');

  expect(request).toHaveBeenCalledWith(
    expect.stringMatching(/\/reports\/24\/html$/),
    expect.objectContaining({
      params: { reporter: 'Alice' },
      responseType: 'blob',
    }),
  );
});

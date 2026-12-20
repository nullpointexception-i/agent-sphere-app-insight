jest.mock('@umijs/max', () => ({ request: jest.fn() }));

import { request } from '@umijs/max';
import { previewWorkbook, uploadWorkbookBatch } from '@/services/insight';

const mapping = {
  sheet: 'Records',
  headerRow: 4,
  columns: { order_no: 3, gross_gmv: 2, refund_amount: 1 },
  units: { gross_gmv: 'FEN', refund_amount: 'CNY' },
  layout: 'layout-id',
} as const;

it('rechecks corrections without importing and sends only the reviewed rule in the matching file slot', async () => {
  const one = new File(['one'], 'one.xlsx');
  const two = new File(['two'], 'two.xlsx');
  const sent: { url: string; body: FormData }[] = [];
  jest.mocked(request).mockImplementation(async (url, options) => {
    sent.push({ url, body: options.data });
    return { data: { sales: { mapping, summary: { grossGmv: 113.25 } } } };
  });
  const review = await previewWorkbook('test', two, mapping);
  expect(sent.map(({ url }) => url)).toEqual([
    '/industry/insight/api/v1/insight/datasets/import/preview',
  ]);
  expect(sent[0].body.get('salesMapping')).toEqual(JSON.stringify(mapping));
  await uploadWorkbookBatch('test', [one, two], {
    salesMappings: [null, review.sales.mapping],
  });
  expect(sent[1].url).toEqual(
    '/industry/insight/api/v1/insight/datasets/import/batch',
  );
  expect(sent[1].body.getAll('files').map((file) => file.name)).toEqual([
    'one.xlsx',
    'two.xlsx',
  ]);
  expect(sent[1].body.get('salesMappings')).toEqual(
    JSON.stringify([null, mapping]),
  );
});

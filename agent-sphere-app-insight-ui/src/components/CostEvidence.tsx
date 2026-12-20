import { useIntl } from '@umijs/max';
import { Alert, Button, Modal, Spin, Table, Typography } from 'antd';
import { useEffect, useState } from 'react';
import {
  type CostRow,
  type CostRows,
  getCostRows,
  MetricResultConflict,
  type PackMetricResult,
} from '@/services/insight';

const FIRST_PAGE = 1;
const FORBIDDEN = 403;

export function CostEvidence({
  token,
  result,
}: {
  token: string;
  result: PackMetricResult;
}) {
  const intl = useIntl();
  const t = (id: string) => intl.formatMessage({ id });
  const [page, setPage] = useState<number>();
  const [rows, setRows] = useState<CostRows>();
  const [error, setError] = useState<string>();
  const show = (next?: number) => {
    setRows(undefined);
    setError(undefined);
    setPage(next);
  };
  useEffect(() => {
    if (!page) return;
    let active = true;
    getCostRows(token, result, page)
      .then((data) => {
        if (active) setRows(data);
      })
      .catch((failure) => {
        if (!active) return;
        if (failure instanceof MetricResultConflict)
          setError('pages.metrics.conflict');
        else if (failure?.response?.status === FORBIDDEN)
          setError('pages.metrics.cost.denied');
        else setError('pages.metrics.cost.unavailable');
      });
    return () => {
      active = false;
    };
  }, [page, token, result]);
  const money = (value: number) =>
    value.toLocaleString(intl.locale, { maximumFractionDigits: 6 });
  const title = t('pages.metrics.cost.rows');
  return (
    <>
      <Button size="small" onClick={() => show(FIRST_PAGE)}>
        {title}
      </Button>
      <Modal
        open={page != null}
        title={title}
        width={780}
        footer={null}
        onCancel={() => show()}
        destroyOnHidden
      >
        {error ? (
          <Alert type="warning" title={t(error)} />
        ) : rows ? (
          <>
            <Typography.Paragraph>
              {intl.formatMessage(
                { id: 'pages.metrics.cost.sheet' },
                {
                  file: rows.source.fileName,
                  sheet: rows.source.sheetName,
                  month: rows.period,
                  version: rows.costVersionId,
                },
              )}
            </Typography.Paragraph>
            <Table<CostRow>
              size="small"
              rowKey="rowNo"
              dataSource={rows.rows}
              scroll={{ x: 'max-content' }}
              pagination={{
                current: rows.page,
                pageSize: rows.size,
                total: rows.total,
                showSizeChanger: false,
                onChange: (current) => show(current),
              }}
              columns={[
                { title: t('pages.metrics.cost.rowNo'), dataIndex: 'rowNo' },
                {
                  title: t('pages.datasources.sales.costProduct'),
                  dataIndex: 'productCode',
                },
                {
                  title: t('pages.datasources.sales.field.material_cost'),
                  dataIndex: 'materialCost',
                  align: 'right',
                  render: money,
                },
                {
                  title: t('pages.datasources.sales.field.labor_cost'),
                  dataIndex: 'laborCost',
                  align: 'right',
                  render: money,
                },
                {
                  title: t(
                    'pages.datasources.sales.field.manufacturing_overhead',
                  ),
                  dataIndex: 'manufacturingOverhead',
                  align: 'right',
                  render: money,
                },
              ]}
            />
          </>
        ) : (
          <Spin />
        )}
      </Modal>
    </>
  );
}

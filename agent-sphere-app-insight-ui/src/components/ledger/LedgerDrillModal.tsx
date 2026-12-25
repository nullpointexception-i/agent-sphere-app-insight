import { InfoCircleFilled } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import { Alert, Modal, Spin, Table, Typography } from 'antd';
import type { LedgerDrill } from '@/services/insight';
import { formatDrillCell } from './ledgerFormat';

interface Props {
  drill: LedgerDrill | null;
  loading: boolean;
  error: string | null;
  onClose: () => void;
}

/** Unified read-only drill: formula alert plus projected source rows. */
export function LedgerDrillModal({ drill, loading, error, onClose }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const columns = (drill?.columns ?? []).map((col) => ({
    title: col,
    dataIndex: col,
    key: col,
    ellipsis: true,
    render: (value: string) => formatDrillCell(col, value),
  }));
  return (
    <Modal
      open={drill != null || loading || error != null}
      title={drill?.title ?? t('drillTitle')}
      footer={null}
      width={960}
      onCancel={onClose}
      destroyOnHidden
    >
      {loading ? (
        <Spin />
      ) : error ? (
        <Alert type="error" showIcon message={error} />
      ) : drill ? (
        <>
          {drill.formula ? (
            <Alert
              type="info"
              showIcon
              icon={<InfoCircleFilled />}
              message={drill.formula}
              style={{ marginBottom: 12 }}
            />
          ) : null}
          <Table
            size="small"
            rowKey={(_, index) => String(index)}
            dataSource={drill.rows}
            columns={columns}
            pagination={{ pageSize: 25, showSizeChanger: false }}
            scroll={{ x: 'max-content' }}
          />
          <Typography.Text type="secondary">
            {t('rowCount', { count: drill.rowCount })}
          </Typography.Text>
        </>
      ) : null}
    </Modal>
  );
}

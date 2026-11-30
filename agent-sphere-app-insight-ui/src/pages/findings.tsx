import { useIntl, useNavigate } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Card,
  Input,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageCapabilityAlert } from '@/components/PageCapabilityAlert';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import { usePageCapability } from '@/hooks/usePageCapability';
import {
  assignFinding,
  type DatasetVersionItem,
  type EvidenceItem,
  type FindingItem,
  getDatasetVersions,
  getEvidence,
  getFindings,
  getPlans,
  type PlanItem,
  scanFindings,
  updateFindingStatus,
} from '@/services/insight';
import { useShell } from '@/shell/context';

interface FindingRow {
  key: string;
  id: number | null;
  rule: string;
  object: string;
  amount: number;
  status: string;
  ownerDepartment?: string | null;
  ownerName?: string | null;
  dueDate?: string | null;
  createdAt?: string | null;
}

interface EvidenceState {
  finding: FindingRow | null;
  items: EvidenceItem[];
  failed: boolean;
}

const EMPTY_EVIDENCE: EvidenceState = {
  finding: null,
  items: [],
  failed: false,
};

const SUGGESTION_RULES = new Set([
  'D01',
  'D02',
  'D03',
  'D04',
  'D05',
  'D06',
  'D07',
  'D08',
  'D09',
]);

function suggestionKey(rule: string | undefined) {
  const code = rule && SUGGESTION_RULES.has(rule) ? rule : 'DEFAULT';
  return `pages.findings.suggestion.${code}`;
}

export default function FindingsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const { datasetVersionId } = usePeriod();
  const capability = usePageCapability('findings');
  const [rows, setRows] = useState<FindingRow[]>([]);
  const [failed, setFailed] = useState(false);
  const [hasDataset, setHasDataset] = useState(true);
  const [scanning, setScanning] = useState(false);
  const [evidence, setEvidence] = useState<EvidenceState>(EMPTY_EVIDENCE);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const [ruleFilter, setRuleFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [relatedPlans, setRelatedPlans] = useState<PlanItem[]>([]);
  const [assignTarget, setAssignTarget] = useState<FindingRow | null>(null);
  const [assignOwnerName, setAssignOwnerName] = useState('');
  const [assignOwnerDepartment, setAssignOwnerDepartment] = useState('');
  const [assignDueDate, setAssignDueDate] = useState('');
  const [assignSaving, setAssignSaving] = useState(false);
  const [compareOpen, setCompareOpen] = useState(false);
  const [versions, setVersions] = useState<DatasetVersionItem[]>([]);
  const [baseVersionId, setBaseVersionId] = useState<number | undefined>();
  const [targetVersionId, setTargetVersionId] = useState<number | undefined>();
  const [compareRows, setCompareRows] = useState<
    Array<{ rule: string; base: number; target: number; delta: number }>
  >([]);
  const [compareBusy, setCompareBusy] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const applyItems = (items: FindingItem[]) => {
    setRows(
      items.map((item, index) => ({
        key: String(item.id ?? `${item.ruleId}-${index}`),
        id: item.id ?? null,
        rule: item.ruleId,
        object: item.objectKey,
        amount: item.amount,
        status: item.status,
        ownerDepartment: item.ownerDepartment,
        ownerName: item.ownerName,
        dueDate: item.dueDate,
        createdAt: item.createdAt,
      })),
    );
  };

  useEffect(() => {
    if (!token || !Number.isFinite(datasetVersionId) || datasetVersionId <= 0) {
      setHasDataset(false);
      return;
    }
    let active = true;
    getFindings(
      token,
      datasetVersionId,
      ruleFilter || undefined,
      statusFilter || undefined,
    )
      .then((items: FindingItem[]) => {
        if (!active) return;
        applyItems(items);
        setFailed(false);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId, ruleFilter, statusFilter]);

  const handleScan = async () => {
    if (!token || datasetVersionId <= 0) {
      setHasDataset(false);
      return;
    }
    setScanning(true);
    try {
      applyItems(await scanFindings(token, datasetVersionId));
      setFailed(false);
    } catch {
      setFailed(true);
    } finally {
      setScanning(false);
    }
  };

  const openAssign = (row: FindingRow) => {
    setAssignTarget(row);
    setAssignOwnerName(row.ownerName ?? '');
    setAssignOwnerDepartment(row.ownerDepartment ?? '');
    setAssignDueDate(row.dueDate ?? '');
  };

  const saveAssign = async () => {
    if (!token || !assignTarget?.id) return;
    setAssignSaving(true);
    try {
      await assignFinding(token, assignTarget.id, {
        ownerName: assignOwnerName || undefined,
        ownerDepartment: assignOwnerDepartment || undefined,
        dueDate: assignDueDate || undefined,
      });
      setAssignTarget(null);
      const items = await getFindings(
        token,
        datasetVersionId,
        ruleFilter || undefined,
        statusFilter || undefined,
      );
      applyItems(items);
    } catch {
      setFailed(true);
    } finally {
      setAssignSaving(false);
    }
  };

  const openEvidence = async (row: FindingRow) => {
    if (!token || !row.id) {
      return;
    }
    setEvidence({ finding: row, items: [], failed: false });
    setRelatedPlans([]);
    getPlans(token, row.id)
      .then(setRelatedPlans)
      .catch(() => setRelatedPlans([]));
    try {
      const items = await getEvidence(token, row.id);
      setEvidence({ finding: row, items, failed: false });
    } catch {
      setEvidence({ finding: row, items: [], failed: true });
    }
  };

  const changeStatus = async (row: FindingRow, status: string) => {
    if (!token || !row.id) {
      return;
    }
    try {
      const updated = await updateFindingStatus(token, row.id, status);
      setRows((previous) =>
        previous.map((item) =>
          item.key === row.key ? { ...item, status: updated.status } : item,
        ),
      );
      setStatusMessage(t('pages.findings.statusUpdated'));
    } catch {
      setStatusMessage(t('pages.findings.statusFailed'));
    }
  };

  const columns: TableColumnsType<FindingRow> = [
    { title: t('pages.overview.table.rule'), dataIndex: 'rule', width: 80 },
    { title: t('pages.overview.table.object'), dataIndex: 'object' },
    {
      title: t('pages.overview.table.amount'),
      dataIndex: 'amount',
      width: 140,
      render: (value: number) => (value ? value.toLocaleString() : '-'),
    },
    {
      title: t('pages.overview.table.status'),
      dataIndex: 'status',
      width: 140,
      render: (value: string) => (
        <Tag>
          {value === 'PENDING'
            ? t('pages.overview.status.pending')
            : value === 'ACKNOWLEDGED'
              ? t('pages.overview.status.acknowledged')
              : value === 'RESOLVED'
                ? t('pages.overview.status.resolved')
                : value}
        </Tag>
      ),
    },
    {
      title: '',
      width: 170,
      render: (_, row) => (
        <Space size={0}>
          {row.status === 'PENDING' ? (
            <Button
              type="link"
              size="small"
              disabled={!row.id}
              onClick={() => void changeStatus(row, 'ACKNOWLEDGED')}
            >
              {t('pages.findings.acknowledge')}
            </Button>
          ) : null}
          {row.status !== 'RESOLVED' ? (
            <Button
              type="link"
              size="small"
              disabled={!row.id}
              onClick={() => void changeStatus(row, 'RESOLVED')}
            >
              {t('pages.findings.resolve')}
            </Button>
          ) : null}
        </Space>
      ),
    },
    {
      title: t('pages.findings.ownerDepartment'),
      dataIndex: 'ownerDepartment',
      width: 130,
      render: (value: string | null) => value ?? '-',
    },
    {
      title: t('pages.findings.ownerName'),
      dataIndex: 'ownerName',
      width: 120,
      render: (value: string | null) => value ?? '-',
    },
    {
      title: t('pages.findings.dueDate'),
      dataIndex: 'dueDate',
      width: 120,
      render: (value: string | null) => value ?? '-',
    },
    {
      title: t('pages.findings.createdAt'),
      dataIndex: 'createdAt',
      width: 180,
      render: (value: string | null) => value ?? '-',
    },
    {
      title: t('pages.findings.overlap'),
      key: 'overlap',
      width: 100,
      render: (_, row) => {
        const count = rows.filter((item) => item.object === row.object).length;
        return count > 1 ? <Tag color="orange">{`×${count}`}</Tag> : '-';
      },
    },
    {
      title: '',
      width: 180,
      render: (_, row) => (
        <Space size={0}>
          <Button
            type="link"
            size="small"
            disabled={!row.id}
            onClick={() => openAssign(row)}
          >
            {t('pages.findings.assign')}
          </Button>
          <Button
            type="link"
            size="small"
            disabled={!row.id}
            onClick={() => void openEvidence(row)}
          >
            {t('pages.findings.evidence')}
          </Button>
        </Space>
      ),
    },
  ];

  const openCompare = () => {
    setCompareOpen(true);
    if (!token) return;
    getDatasetVersions(token)
      .then((data) => setVersions(data.slice(0, 20)))
      .catch(() => setVersions([]));
  };

  const runCompare = async () => {
    if (!token || !baseVersionId || !targetVersionId) return;
    setCompareBusy(true);
    try {
      const [baseItems, targetItems] = await Promise.all([
        getFindings(token, baseVersionId),
        getFindings(token, targetVersionId),
      ]);
      const counts = (items: FindingItem[]) =>
        items.reduce<Record<string, number>>((acc, item) => {
          acc[item.ruleId] = (acc[item.ruleId] ?? 0) + 1;
          return acc;
        }, {});
      const baseCounts = counts(baseItems);
      const targetCounts = counts(targetItems);
      const rules = Array.from(
        new Set([...Object.keys(baseCounts), ...Object.keys(targetCounts)]),
      ).sort();
      setCompareRows(
        rules.map((rule) => ({
          rule,
          base: baseCounts[rule] ?? 0,
          target: targetCounts[rule] ?? 0,
          delta: (targetCounts[rule] ?? 0) - (baseCounts[rule] ?? 0),
        })),
      );
    } catch {
      setFailed(true);
    } finally {
      setCompareBusy(false);
    }
  };

  const ruleGroups = Object.values(
    rows.reduce<
      Record<string, { rule: string; count: number; amount: number }>
    >((acc, row) => {
      const current = acc[row.rule] ?? {
        rule: row.rule,
        count: 0,
        amount: 0,
      };
      current.count += 1;
      current.amount += row.amount ?? 0;
      acc[row.rule] = current;
      return acc;
    }, {}),
  ).sort((left, right) => right.amount - left.amount);

  return (
    <PageShell
      title={t('pages.findings.title')}
      description={t('pages.findings.description')}
    >
      <PageCapabilityAlert capability={capability} />
      {!hasDataset ? (
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.findings.noDatasetTitle')}
          description={t('pages.findings.noDataset')}
        />
      ) : null}
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.findings.loadFailed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }}>
        <Button
          type="primary"
          loading={scanning}
          disabled={!hasDataset}
          onClick={handleScan}
        >
          {t('pages.findings.scan')}
        </Button>
        {statusMessage ? (
          <Typography.Text type="secondary">{statusMessage}</Typography.Text>
        ) : null}
        <Select
          allowClear
          value={ruleFilter || undefined}
          placeholder={t('pages.overview.table.rule')}
          onChange={(value) => setRuleFilter(value ?? '')}
          options={[
            'D01',
            'D02',
            'D03',
            'D04',
            'D05',
            'D06',
            'D07',
            'D08',
            'D09',
          ].map((value) => ({ value, label: value }))}
          style={{ width: 110 }}
        />
        <Select
          allowClear
          value={statusFilter || undefined}
          placeholder={t('common.status')}
          onChange={(value) => setStatusFilter(value ?? '')}
          options={['PENDING', 'ACKNOWLEDGED', 'RESOLVED'].map((value) => ({
            value,
            label: value,
          }))}
          style={{ width: 150 }}
        />
        <Button onClick={() => navigate('/trace')}>{t('menu.trace')}</Button>
        <Button onClick={openCompare}>{t('pages.findings.compare')}</Button>
      </Space>
      {ruleGroups.length ? (
        <Card
          size="small"
          title={t('pages.findings.ruleGroups')}
          style={{ marginBottom: 12 }}
        >
          <Table
            size="small"
            rowKey="rule"
            pagination={false}
            dataSource={ruleGroups}
            columns={[
              {
                title: t('pages.overview.table.rule'),
                dataIndex: 'rule',
                width: 120,
              },
              {
                title: t('pages.findings.ruleCount'),
                dataIndex: 'count',
                width: 100,
              },
              {
                title: t('pages.findings.ruleAmount'),
                dataIndex: 'amount',
                render: (value: number) => value.toLocaleString(),
              },
            ]}
          />
        </Card>
      ) : null}
      <Table
        size="small"
        rowKey="key"
        columns={columns}
        dataSource={rows}
        pagination={false}
        locale={{ emptyText: t('pages.findings.empty') }}
      />

      <Modal
        open={Boolean(evidence.finding)}
        title={t('pages.findings.evidenceTitle')}
        footer={null}
        width={640}
        onCancel={() => setEvidence(EMPTY_EVIDENCE)}
      >
        <Typography.Paragraph type="secondary">
          {evidence.finding?.object ?? ''}
        </Typography.Paragraph>
        {evidence.failed ? (
          <Alert
            type="warning"
            showIcon
            title={t('pages.findings.evidenceFailed')}
          />
        ) : (
          <Table
            size="small"
            rowKey="id"
            pagination={false}
            dataSource={evidence.items}
            locale={{ emptyText: t('pages.findings.evidenceEmpty') }}
            columns={[
              {
                title: t('pages.findings.evidenceSource'),
                dataIndex: 'sourceObject',
              },
              {
                title: t('pages.findings.evidenceObject'),
                dataIndex: 'objectKey',
                width: 180,
              },
              {
                title: t('pages.findings.evidenceType'),
                dataIndex: 'objectType',
                width: 120,
                render: (value: string | null | undefined) => value || '-',
              },
              {
                title: t('pages.findings.evidenceCreatedAt'),
                dataIndex: 'createdAt',
                width: 180,
                render: (value: string | null | undefined) => value || '-',
              },
              {
                title: t('pages.findings.evidenceRecalculation'),
                dataIndex: 'recalculation',
                width: 220,
                render: (value: string | null | undefined) =>
                  value ? (
                    <Typography.Text ellipsis style={{ maxWidth: 200 }}>
                      {value}
                    </Typography.Text>
                  ) : (
                    '-'
                  ),
              },
              {
                title: t('pages.findings.evidenceRef'),
                dataIndex: 'queryRef',
                width: 120,
              },
            ]}
          />
        )}
        <Typography.Title level={5} style={{ marginTop: 16 }}>
          {t('pages.findings.suggestion')}
        </Typography.Title>
        <Typography.Paragraph type="secondary">
          {evidence.finding ? t(suggestionKey(evidence.finding.rule)) : '-'}
        </Typography.Paragraph>
        <Typography.Title level={5} style={{ marginTop: 16 }}>
          {t('pages.findings.relatedPlans')}
        </Typography.Title>
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={relatedPlans}
          locale={{ emptyText: t('pages.findings.relatedPlansEmpty') }}
          columns={[
            { title: t('pages.actions.title'), dataIndex: 'title' },
            {
              title: t('common.status'),
              dataIndex: 'status',
              width: 120,
              render: (value: string) => <Tag>{value}</Tag>,
            },
            { title: t('pages.plans.period'), dataIndex: 'period', width: 100 },
          ]}
        />
      </Modal>
      <Modal
        open={compareOpen}
        title={t('pages.findings.compare')}
        width={640}
        footer={null}
        onCancel={() => setCompareOpen(false)}
      >
        <Space style={{ marginBottom: 12 }} wrap>
          <Select
            placeholder={t('pages.findings.compareBase')}
            value={baseVersionId}
            onChange={setBaseVersionId}
            options={versions.map((item) => ({
              value: item.id,
              label: `${item.version} · ${item.asOf ?? '-'}`,
            }))}
            style={{ width: 220 }}
          />
          <Select
            placeholder={t('pages.findings.compareTarget')}
            value={targetVersionId}
            onChange={setTargetVersionId}
            options={versions.map((item) => ({
              value: item.id,
              label: `${item.version} · ${item.asOf ?? '-'}`,
            }))}
            style={{ width: 220 }}
          />
          <Button
            type="primary"
            loading={compareBusy}
            disabled={!baseVersionId || !targetVersionId}
            onClick={() => void runCompare()}
          >
            {t('pages.findings.compareRun')}
          </Button>
        </Space>
        <Table
          size="small"
          rowKey="rule"
          pagination={false}
          dataSource={compareRows}
          locale={{ emptyText: t('pages.findings.compareEmpty') }}
          columns={[
            { title: t('pages.overview.table.rule'), dataIndex: 'rule' },
            {
              title: t('pages.findings.compareBase'),
              dataIndex: 'base',
              width: 110,
            },
            {
              title: t('pages.findings.compareTarget'),
              dataIndex: 'target',
              width: 110,
            },
            {
              title: t('pages.findings.compareDelta'),
              dataIndex: 'delta',
              width: 110,
              render: (value: number) => (
                <Tag
                  color={value > 0 ? 'red' : value < 0 ? 'green' : 'default'}
                >
                  {value > 0 ? `+${value}` : value}
                </Tag>
              ),
            },
          ]}
        />
      </Modal>

      <Modal
        open={Boolean(assignTarget)}
        title={t('pages.findings.assign')}
        okText={t('common.save')}
        confirmLoading={assignSaving}
        onOk={() => void saveAssign()}
        onCancel={() => setAssignTarget(null)}
      >
        <Space orientation="vertical" size={12} style={{ width: '100%' }}>
          <Input
            value={assignOwnerDepartment}
            onChange={(event) => setAssignOwnerDepartment(event.target.value)}
            placeholder={t('pages.findings.ownerDepartment')}
          />
          <Input
            value={assignOwnerName}
            onChange={(event) => setAssignOwnerName(event.target.value)}
            placeholder={t('pages.findings.ownerName')}
          />
          <Input
            value={assignDueDate}
            onChange={(event) => setAssignDueDate(event.target.value)}
            placeholder="YYYY-MM-DD"
          />
        </Space>
      </Modal>
    </PageShell>
  );
}

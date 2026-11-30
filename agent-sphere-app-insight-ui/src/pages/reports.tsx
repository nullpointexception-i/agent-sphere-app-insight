import { useIntl, useNavigate } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Card,
  Checkbox,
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
  compareReport,
  createReport,
  createReportTemplate,
  downloadReportHtml,
  getKnowledge,
  getPackManifest,
  getReportHtml,
  getReports,
  getReportTemplates,
  type KnowledgeItem,
  type PackReportChapter,
  publishReportTemplate,
  type ReportCompare,
  type ReportItem,
  type ReportTemplateItem,
  reviewReport,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const SECTIONS = ['SUMMARY', 'METRICS', 'FINDINGS', 'ACTIONS'];
const DEFAULT_SECTIONS = ['SUMMARY', 'METRICS', 'FINDINGS'];

export default function ReportsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const { period, datasetVersionId } = usePeriod();
  const capability = usePageCapability('reports');
  const [reports, setReports] = useState<ReportItem[]>([]);
  const [statusFilter, setStatusFilter] = useState<string | undefined>();
  const [sections, setSections] = useState<string[]>(DEFAULT_SECTIONS);
  const [chapters, setChapters] = useState<PackReportChapter[]>([]);
  const [previewHtml, setPreviewHtml] = useState<string | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [templates, setTemplates] = useState<ReportTemplateItem[]>([]);
  const [templateId, setTemplateId] = useState<number | undefined>();
  const [detail, setDetail] = useState<ReportItem | null>(null);
  const [htmlDetail, setHtmlDetail] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [templateOpen, setTemplateOpen] = useState(false);
  const [templateName, setTemplateName] = useState('');
  const [templateSections, setTemplateSections] =
    useState<string[]>(DEFAULT_SECTIONS);
  const [templateSaving, setTemplateSaving] = useState(false);
  const [scope, setScope] = useState('ALL');
  const [baseId, setBaseId] = useState<number | undefined>();
  const [targetId, setTargetId] = useState<number | undefined>();
  const [compare, setCompare] = useState<ReportCompare | null>(null);
  const [knowledgeItems, setKnowledgeItems] = useState<KnowledgeItem[]>([]);
  const [knowledgeIds, setKnowledgeIds] = useState<number[]>([]);
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    if (!token) return;
    getReports(token)
      .then(setReports)
      .catch(() => setReports([]));
    getReportTemplates(token)
      .then(setTemplates)
      .catch(() => setError(t('pages.reports.templateFailed')));
  };

  useEffect(() => {
    load();
  }, [token]);

  useEffect(() => {
    if (!token) return;
    getKnowledge(token, undefined, undefined, 'PUBLISHED')
      .then(setKnowledgeItems)
      .catch(() => setKnowledgeItems([]));
  }, [token]);

  useEffect(() => {
    if (!token) return;
    getPackManifest(token, packCode)
      .then((manifest) => {
        const list = [...(manifest.reportChapters ?? [])].sort(
          (left, right) => (left.sort ?? 0) - (right.sort ?? 0),
        );
        setChapters(list);
        const defaults = list
          .filter((chapter) => chapter.defaultSelected !== false)
          .map((chapter) => chapter.code);
        if (defaults.length) setSections(defaults);
      })
      .catch(() => setChapters([]));
  }, [token, packCode]);

  const create = async () => {
    if (!token) {
      setError(t('pages.reports.noToken'));
      return;
    }
    if (!Number.isFinite(datasetVersionId) || datasetVersionId <= 0) {
      setError(t('pages.reports.noDataset'));
      return;
    }
    setCreating(true);
    setError(null);
    setPreviewLoading(true);
    try {
      const created = await createReport(token, {
        period,
        datasetVersionId,
        scope,
        templateId,
        sections,
        knowledgeIds,
      });
      if (created?.id) {
        setPreviewHtml(await getReportHtml(token, created.id));
      }
      load();
    } catch {
      setError(t('pages.reports.createFailed'));
    } finally {
      setCreating(false);
      setPreviewLoading(false);
    }
  };

  const saveTemplate = async () => {
    if (!token || !templateName.trim() || templateSections.length === 0) return;
    setTemplateSaving(true);
    try {
      const saved = await createReportTemplate(token, {
        name: templateName,
        sections: templateSections,
        scope: 'ALL',
      });
      setTemplateOpen(false);
      setTemplateName('');
      setTemplateSections(DEFAULT_SECTIONS);
      setTemplateId(saved.id);
      load();
    } catch {
      setError(t('pages.reports.templateFailed'));
    } finally {
      setTemplateSaving(false);
    }
  };

  const publishTemplate = async (id: number) => {
    if (!token) return;
    try {
      await publishReportTemplate(token, id);
      load();
    } catch {
      setError(t('pages.reports.templateFailed'));
    }
  };

  const view = async (row: ReportItem) => {
    setDetail(row);
    setHtmlDetail(null);
    if (!token) return;
    try {
      setHtmlDetail(await getReportHtml(token, row.id));
    } catch {
      setHtmlDetail('');
    }
  };

  const download = async (row: ReportItem) => {
    if (!token) return;
    try {
      const blob = await downloadReportHtml(token, row.id);
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `report-${row.period}-${row.id}.html`;
      link.click();
      URL.revokeObjectURL(url);
    } catch {
      setError(t('pages.reports.downloadFailed'));
    }
  };

  const review = async (row: ReportItem, status: string) => {
    if (!token) return;
    try {
      await reviewReport(token, row.id, status);
      load();
    } catch {
      setError(t('pages.reports.templateFailed'));
    }
  };

  const runCompare = async () => {
    if (!token || !baseId || !targetId) {
      setError(t('pages.reports.noCompare'));
      return;
    }
    try {
      setCompare(await compareReport(token, targetId, baseId));
    } catch {
      setError(t('pages.reports.compareFailed'));
    }
  };

  const columns: TableColumnsType<ReportItem> = [
    { title: t('pages.reports.period'), dataIndex: 'period', width: 110 },
    { title: t('pages.reports.scope'), dataIndex: 'scope', width: 100 },
    {
      title: t('pages.reports.templateName'),
      dataIndex: 'templateName',
      width: 180,
      render: (value: string | null, row) =>
        value ? `${value} v${row.templateVersion ?? 1}` : '-',
    },
    {
      title: t('pages.reports.status'),
      dataIndex: 'status',
      width: 100,
      render: (value: string) => <Tag>{value}</Tag>,
    },
    {
      title: t('pages.reports.review'),
      dataIndex: 'reviewStatus',
      width: 120,
      render: (value: string | null | undefined) => (
        <Tag>{value ?? 'DRAFT'}</Tag>
      ),
    },
    { title: t('pages.reports.version'), dataIndex: 'datasetVersion' },
    { title: t('pages.reports.createdAt'), dataIndex: 'createdAt' },
    {
      title: '',
      width: 280,
      render: (_, row) => (
        <Space size={0}>
          <Button type="link" size="small" onClick={() => void view(row)}>
            {t('pages.reports.view')}
          </Button>
          <Button type="link" size="small" onClick={() => void download(row)}>
            {t('pages.reports.download')}
          </Button>
          {!row.reviewStatus || row.reviewStatus === 'DRAFT' ? (
            <Button
              type="link"
              size="small"
              onClick={() => void review(row, 'REVIEWED')}
            >
              {t('pages.reports.reviewSubmit')}
            </Button>
          ) : null}
          {row.reviewStatus === 'REVIEWED' ? (
            <Button
              type="link"
              size="small"
              onClick={() => void review(row, 'PUBLISHED')}
            >
              {t('pages.reports.reviewPublish')}
            </Button>
          ) : null}
        </Space>
      ),
    },
  ];

  return (
    <PageShell
      title={t('menu.reports')}
      description={t('pages.reports.description')}
    >
      <PageCapabilityAlert capability={capability} />
      <Card
        size="small"
        title={t('pages.reports.templatesTitle')}
        extra={
          <Button size="small" onClick={() => setTemplateOpen(true)}>
            {t('pages.reports.templateCreate')}
          </Button>
        }
        style={{ marginBottom: 16 }}
      >
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={templates}
          locale={{ emptyText: t('pages.reports.empty') }}
          columns={[
            {
              title: t('pages.reports.templateName'),
              dataIndex: 'name',
            },
            {
              title: t('pages.reports.templateVersion'),
              dataIndex: 'version',
              width: 110,
            },
            {
              title: t('pages.reports.templateSections'),
              dataIndex: 'sections',
              render: (value: string[]) =>
                value.map((section) => (
                  <Tag key={section}>
                    {t(`pages.reports.section.${section}`)}
                  </Tag>
                )),
            },
            {
              title: t('common.status'),
              dataIndex: 'status',
              width: 110,
              render: (value: string) => (
                <Tag color={value === 'PUBLISHED' ? 'green' : 'gold'}>
                  {value}
                </Tag>
              ),
            },
            {
              title: '',
              width: 100,
              render: (_, row) =>
                row.status !== 'PUBLISHED' ? (
                  <Button
                    type="link"
                    size="small"
                    onClick={() => void publishTemplate(row.id)}
                  >
                    {t('pages.reports.templatePublish')}
                  </Button>
                ) : null,
            },
          ]}
        />
      </Card>

      <Space style={{ marginBottom: 16 }} wrap>
        <Typography.Text type="secondary">{period || '-'}</Typography.Text>
        <Select
          value={scope}
          onChange={setScope}
          options={[
            { value: 'ALL', label: t('pages.reports.scopeAll') },
            { value: 'DEPT', label: t('pages.reports.scopeDept') },
            { value: 'SECTOR', label: t('pages.reports.scopeSector') },
          ]}
          style={{ width: 140 }}
        />
        <Select
          allowClear
          value={templateId}
          placeholder={t('pages.reports.templatesTitle')}
          options={templates
            .filter((item) => item.status === 'PUBLISHED')
            .map((item) => ({
              value: item.id,
              label: `${item.name} v${item.version}`,
            }))}
          onChange={setTemplateId}
          style={{ width: 220 }}
        />
        <Select
          allowClear
          value={statusFilter}
          placeholder={t('common.status')}
          options={[
            { value: 'DRAFT', label: 'DRAFT' },
            { value: 'REVIEWED', label: 'REVIEWED' },
            { value: 'PUBLISHED', label: 'PUBLISHED' },
          ]}
          onChange={setStatusFilter}
          style={{ width: 140 }}
        />
        <Select
          mode="multiple"
          allowClear
          value={knowledgeIds}
          placeholder={t('pages.reports.knowledgeRefs')}
          options={knowledgeItems.map((item) => ({
            value: item.id,
            label: item.title,
          }))}
          onChange={setKnowledgeIds}
          optionFilterProp="label"
          maxTagCount="responsive"
          style={{ minWidth: 220, maxWidth: 360 }}
        />
        <Button type="primary" loading={creating} onClick={create}>
          {t('pages.reports.create')}
        </Button>
        <Button onClick={() => navigate('/deliveries')}>
          {t('menu.deliveries')}
        </Button>
        <Button onClick={() => navigate('/budgets')}>
          {t('menu.budgets')}
        </Button>
      </Space>

      <Card
        size="small"
        title={t('pages.reports.templateSections')}
        style={{ marginBottom: 16 }}
      >
        <Checkbox.Group
          value={sections}
          onChange={(values) => setSections(values as string[])}
          options={(chapters.length
            ? chapters
            : SECTIONS.map((section) => ({
                code: section,
                title: t(`pages.reports.section.${section}`),
              }))
          ).map((chapter) => ({
            value: chapter.code,
            label: chapter.title,
          }))}
        />
        <Space style={{ marginTop: 8 }}>
          <Button
            type="link"
            size="small"
            onClick={() =>
              setSections(
                (chapters.length
                  ? chapters
                  : SECTIONS.map((code) => ({ code }))
                ).map((chapter) => chapter.code),
              )
            }
          >
            {t('pages.reports.selectAll')}
          </Button>
          <Button type="link" size="small" onClick={() => setSections([])}>
            {t('pages.reports.clear')}
          </Button>
        </Space>
      </Card>

      {previewLoading || previewHtml ? (
        <Card
          size="small"
          loading={previewLoading}
          title={t('pages.reports.detailTitle')}
          style={{ marginBottom: 16 }}
        >
          {previewHtml ? (
            <iframe
              title={t('pages.reports.detailTitle')}
              srcDoc={previewHtml}
              style={{ width: '100%', height: 520, border: 0 }}
              sandbox=""
            />
          ) : null}
        </Card>
      ) : null}

      {error ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.reports.errorTitle')}
          description={error}
        />
      ) : null}

      <Card size="small" style={{ marginBottom: 16 }}>
        <Table
          size="small"
          rowKey="id"
          columns={columns}
          dataSource={reports.filter(
            (item) => !statusFilter || item.reviewStatus === statusFilter,
          )}
          pagination={false}
          locale={{ emptyText: t('pages.reports.empty') }}
        />
      </Card>

      <Card size="small" title={t('pages.reports.compareTitle')}>
        <Space wrap style={{ marginBottom: 12 }}>
          <Select
            value={baseId}
            placeholder={t('pages.reports.compareBase')}
            options={reports.map((item) => ({
              value: item.id,
              label: `${item.period} · ${item.templateName ?? item.id}`,
            }))}
            onChange={setBaseId}
            style={{ width: 220 }}
          />
          <Select
            value={targetId}
            placeholder={t('pages.reports.compareTarget')}
            options={reports.map((item) => ({
              value: item.id,
              label: `${item.period} · ${item.templateName ?? item.id}`,
            }))}
            onChange={setTargetId}
            style={{ width: 220 }}
          />
          <Button onClick={() => void runCompare()}>
            {t('pages.reports.compare')}
          </Button>
        </Space>
        {compare ? (
          <Table
            size="small"
            rowKey="code"
            pagination={false}
            dataSource={compare.metrics}
            columns={[
              {
                title: t('pages.reports.compareMetric'),
                dataIndex: 'code',
                width: 140,
              },
              {
                title: t('pages.reports.compareBase'),
                dataIndex: 'base',
              },
              {
                title: t('pages.reports.compareTarget'),
                dataIndex: 'target',
              },
              {
                title: t('pages.reports.compareDelta'),
                dataIndex: 'delta',
              },
            ]}
          />
        ) : null}
        {compare ? (
          <Typography.Text type="secondary">
            {`${t('pages.reports.compareFindings')}: ${compare.baseFindingCount} → ${compare.targetFindingCount}`}
          </Typography.Text>
        ) : null}
        {compare ? (
          <Space wrap style={{ marginTop: 8 }}>
            <Typography.Text type="secondary">
              {t('pages.reports.templateSections')}:
            </Typography.Text>
            {(compare.base.sections ?? []).map((section) => (
              <Tag key={`base-${section}`}>{section}</Tag>
            ))}
            <Typography.Text type="secondary">→</Typography.Text>
            {(compare.target.sections ?? []).map((section) => (
              <Tag key={`target-${section}`}>{section}</Tag>
            ))}
          </Space>
        ) : null}
      </Card>

      <Modal
        open={Boolean(detail)}
        title={t('pages.reports.detailTitle')}
        footer={null}
        width={720}
        onCancel={() => setDetail(null)}
      >
        {htmlDetail ? (
          <iframe
            title={t('pages.reports.detailTitle')}
            srcDoc={htmlDetail}
            style={{ width: '100%', height: 480, border: 0 }}
            sandbox=""
          />
        ) : (
          <Typography.Paragraph copyable={Boolean(detail?.jsonBody)}>
            {detail?.jsonBody ?? ''}
          </Typography.Paragraph>
        )}
      </Modal>

      <Modal
        open={templateOpen}
        title={t('pages.reports.templateCreate')}
        okText={t('common.save')}
        confirmLoading={templateSaving}
        onOk={() => void saveTemplate()}
        onCancel={() => setTemplateOpen(false)}
      >
        <Space orientation="vertical" style={{ width: '100%' }}>
          <Input
            value={templateName}
            onChange={(event) => setTemplateName(event.target.value)}
            placeholder={t('pages.reports.templateName')}
          />
          <Checkbox.Group
            value={templateSections}
            onChange={(values) => setTemplateSections(values as string[])}
            options={SECTIONS.map((section) => ({
              value: section,
              label: t(`pages.reports.section.${section}`),
            }))}
          />
        </Space>
      </Modal>
    </PageShell>
  );
}

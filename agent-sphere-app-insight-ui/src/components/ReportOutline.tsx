import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Checkbox,
  Input,
  Modal,
  Radio,
  Select,
  Space,
  Tag,
  Typography,
} from 'antd';
import {
  type Dispatch,
  type SetStateAction,
  useEffect,
  useMemo,
  useState,
} from 'react';
import { CostExpenseRankingEditor } from '@/components/CostExpenseRankingEditor';
import {
  CostExpenseReport,
  supportsCostExpense,
} from '@/components/CostExpenseReport';
import { MonthlyReport } from '@/components/MonthlyReport';
import {
  OrderValueReport,
  supportsOrderValue,
} from '@/components/OrderValueReport';
import { OutlineAssistant } from '@/components/OutlineAssistant';
import { RankingEditor, RankingSummary } from '@/components/RankingEditor';
import {
  type ReportMetricSelection,
  useReportSelection,
} from '@/context/PeriodContext';
import { useReportOutline } from '@/hooks/useReportOutline';
import { validCostRules } from '@/services/costRanking';
import { validExpenseRules } from '@/services/expenseRanking';
import {
  createReportTemplate,
  getReportPerspectives,
  getReportTemplates,
  getReportTemplateVersions,
  previewReportTemplateUpdate,
  type ReportOutlineRequest,
  type ReportPerspective,
  type ReportTemplateDiff,
  type ReportTemplateInput,
  type ReportTemplateItem,
  saveReportTemplateAs,
  updateReportTemplate,
} from '@/services/insight';
import { reportSectionsForMetric } from '@/services/reportMetrics';
import { validRules } from '@/services/salesRanking';
import { useShell } from '@/shell/context';

const ENTERPRISE_SCOPE = 'ALL';
const AOV_METRIC = 'AOV';
const ORDER_VALUE_SECTION = 'ORDER_VALUE';

type TemplateAction = 'CREATE' | 'UPDATE' | 'SAVE_AS';

function includedSections(selection: ReportMetricSelection) {
  const sections = reportSectionsForMetric(
    selection.result.metricCode,
    selection.perspective,
  );
  return sections.length
    ? sections
    : selection.result.metricCode === AOV_METRIC
      ? [ORDER_VALUE_SECTION]
      : [];
}

export function ReportOutline({ onSaved }: { onSaved: () => void }) {
  const intl = useIntl();
  const token = useShell().getToken();
  const [catalog, setCatalog] = useState<ReportPerspective[]>();
  const [templates, setTemplates] = useState<ReportTemplateItem[]>([]);
  useEffect(() => {
    if (!token) return;
    let active = true;
    getReportPerspectives(token)
      .then((views) => {
        if (active) setCatalog(views);
      })
      .catch(() => {
        if (active) setCatalog([]);
      });
    getReportTemplates(token)
      .then((items) => {
        if (active) setTemplates(items);
      })
      .catch(() => {
        if (active) setTemplates([]);
      });
    return () => {
      active = false;
    };
  }, [token]);

  return (
    <Card
      title={intl.formatMessage({ id: 'pages.reports.outline.title' })}
      loading={Boolean(token) && !catalog}
      style={{ marginBottom: 16 }}
    >
      {token && catalog?.length ? (
        <OutlineEditor
          catalog={catalog}
          templates={templates}
          setTemplates={setTemplates}
          onSaved={onSaved}
        />
      ) : (
        <Alert
          type="warning"
          title={intl.formatMessage({
            id: token
              ? 'pages.reports.outline.loadFailed'
              : 'pages.reports.noToken',
          })}
        />
      )}
    </Card>
  );
}

function OutlineEditor({
  catalog,
  templates,
  setTemplates,
  onSaved,
}: {
  onSaved: () => void;
  catalog: ReportPerspective[];
  templates: ReportTemplateItem[];
  setTemplates: Dispatch<SetStateAction<ReportTemplateItem[]>>;
}) {
  const intl = useIntl();
  const token = useShell().getToken();
  const { removeResult } = useReportSelection();
  const text = (name: string) =>
    intl.formatMessage({ id: `pages.reports.outline.${name}` });
  const [selectedTemplate, setSelectedTemplate] =
    useState<ReportTemplateItem>();
  const templateId = selectedTemplate?.id;
  const [sectionTitles, setSectionTitles] = useState<Record<string, string>>(
    {},
  );
  const {
    month,
    businessMonth,
    versions: monthlyVersions,
    chooseVersion,
    available,
    loading,
    setDraftMonth,
    view,
    chooseView,
    selected,
    setSelected,
    selections,
    selectionConflict,
    salesRankings,
    setSalesRankings,
    rankingFields,
    costRankings,
    setCostRankings,
    costRankingFields,
    expenseRankings,
    setExpenseRankings,
    expenseRankingFields,
    canConfirm,
    confirm,
    submitting,
    confirmed,
    failed,
  } = useReportOutline(templateId, sectionTitles);
  const [editingSection, setEditingSection] = useState<string>();
  const [templateAction, setTemplateAction] = useState<TemplateAction>();
  const [templateName, setTemplateName] = useState('');
  const [templateSaving, setTemplateSaving] = useState(false);
  const [templateError, setTemplateError] = useState(false);
  const [diff, setDiff] = useState<ReportTemplateDiff>();
  const [versions, setVersions] = useState<ReportTemplateItem[]>();
  const [versionsLoading, setVersionsLoading] = useState(false);

  const rankingDimensions = useMemo(
    () =>
      view?.code === 'SALES'
        ? rankingFields
        : costRankingFields === undefined || expenseRankingFields === undefined
          ? undefined
          : [...(costRankingFields ?? []), ...(expenseRankingFields ?? [])],
    [view?.code, rankingFields, costRankingFields, expenseRankingFields],
  );
  const perspectiveTemplates = useMemo(() => {
    const latest = templates.filter(
      (item) => item.perspective && item.perspective === view?.code,
    );
    // The catalog lists only latest versions. A selected historical version keeps its own identity.
    return selectedTemplate && !latest.some((item) => item.id === templateId)
      ? [selectedTemplate, ...latest]
      : latest;
  }, [templates, view?.code, selectedTemplate, templateId]);

  useEffect(() => {
    if (!selected.length) {
      setEditingSection(undefined);
      return;
    }
    setEditingSection((current) =>
      current && selected.includes(current) ? current : selected[0],
    );
  }, [selected]);

  const selectView = (next?: ReportPerspective) => {
    chooseView(next);
    setSelectedTemplate(undefined);
    setSectionTitles({});
    setEditingSection(undefined);
    setDiff(undefined);
    setTemplateError(false);
  };

  const selectionSeed = selections
    .filter((item) => item?.result)
    .map((item) => `${item.key}:${item.result?.id ?? ''}`)
    .join('|');
  useEffect(() => {
    const included = selections.filter((item) => item?.result);
    const seed = included.at(-1);
    if (!seed || !selectionSeed) return;
    const next = catalog.find((item) => item.code === seed.perspective);
    if (!next) return;
    const seededSections = included
      .filter((item) => item.perspective === seed.perspective)
      .flatMap(includedSections)
      .filter((code, index, values) => values.indexOf(code) === index);
    chooseView(next);
    setSelected(seededSections.length ? seededSections : next.sections);
    setSelectedTemplate(undefined);
    setSectionTitles({});
    setEditingSection(undefined);
    setDiff(undefined);
    setTemplateError(false);
  }, [catalog, selectionSeed]);

  const applyTemplate = (template?: ReportTemplateItem) => {
    if (template && template.perspective !== view?.code) return;
    setSelectedTemplate(template);
    setTemplateError(false);
    const rules = template?.displayParams?.salesRankings;
    const costs = template?.displayParams?.costRankings;
    const expenses = template?.displayParams?.expenseRankings;
    setSalesRankings(view?.code === 'SALES' && validRules(rules) ? rules : []);
    setCostRankings(
      view?.code !== 'SALES' && validCostRules(costs) ? costs : [],
    );
    setExpenseRankings(
      view?.code !== 'SALES' && validExpenseRules(expenses) ? expenses : [],
    );
    if (!template) {
      setSectionTitles({});
      return;
    }
    setSelected(template.sections);
    setSectionTitles(template.sectionTitles ?? {});
    setEditingSection(template.sections[0]);
  };

  const moveSection = (code: string, offset: number) => {
    const index = selected.indexOf(code);
    const target = index + offset;
    if (index < 0 || target < 0 || target >= selected.length) return;
    const next = [...selected];
    next.splice(index, 1);
    next.splice(target, 0, code);
    setSelected(next);
  };

  const changeSelected = (next: string[]) => {
    setSelected(next);
    setSectionTitles((current) =>
      Object.fromEntries(
        Object.entries(current).filter(([code]) => next.includes(code)),
      ),
    );
  };

  const input = (name: string): ReportTemplateInput | undefined => {
    if (!view || !name.trim() || !selected.length) return undefined;
    return {
      name: name.trim(),
      perspective: view.code,
      scope: ENTERPRISE_SCOPE,
      sections: selected,
      sectionTitles,
      displayParams: {
        ...selectedTemplate?.displayParams,
        ...(view.code === 'SALES' ? { salesRankings } : {}),
        ...(view.code !== 'SALES' ? { costRankings, expenseRankings } : {}),
      },
      expectedVersion: selectedTemplate?.version,
    };
  };

  const finishSave = (saved: ReportTemplateItem) => {
    setTemplates((current) => [
      saved,
      ...current.filter((item) => item.id !== saved.id),
    ]);
    setSelectedTemplate(saved);
    setSectionTitles(saved.sectionTitles ?? {});
    setTemplateAction(undefined);
    setTemplateName('');
    setDiff(undefined);
    setTemplateError(false);
  };

  const saveTemplate = async () => {
    if (!token || !view) return;
    const body = input(templateName);
    if (!body) {
      setTemplateError(true);
      return;
    }
    setTemplateSaving(true);
    try {
      const saved =
        templateAction === 'UPDATE' && selectedTemplate
          ? await updateReportTemplate(token, selectedTemplate.id, body)
          : templateAction === 'SAVE_AS' && selectedTemplate
            ? await saveReportTemplateAs(token, selectedTemplate.id, body)
            : await createReportTemplate(token, body);
      finishSave(saved);
    } catch {
      setTemplateError(true);
    } finally {
      setTemplateSaving(false);
    }
  };

  const previewUpdate = async () => {
    if (!token || !selectedTemplate) return;
    const body = input(templateName);
    if (!body) {
      setTemplateError(true);
      return;
    }
    setTemplateSaving(true);
    try {
      setDiff(
        await previewReportTemplateUpdate(token, selectedTemplate.id, body),
      );
      setTemplateError(false);
    } catch {
      setTemplateError(true);
    } finally {
      setTemplateSaving(false);
    }
  };

  const openTemplateAction = (action: TemplateAction) => {
    setTemplateAction(action);
    setTemplateError(false);
    setDiff(undefined);
    setTemplateName(action === 'UPDATE' ? (selectedTemplate?.name ?? '') : '');
  };

  const openVersions = async () => {
    if (!token || !selectedTemplate) return;
    setVersionsLoading(true);
    try {
      setVersions(await getReportTemplateVersions(token, selectedTemplate.id));
    } catch {
      setTemplateError(true);
    } finally {
      setVersionsLoading(false);
    }
  };

  return (
    <Space orientation="vertical" size="middle" style={{ width: '100%' }}>
      <Space wrap>
        <Typography.Text>{text('month')}</Typography.Text>
        <Select
          aria-label={text('month')}
          style={{ width: 144 }}
          value={businessMonth?.period}
          options={available.map(({ period }) => ({
            value: period,
            label: period,
          }))}
          onChange={setDraftMonth}
          loading={loading}
          disabled={loading || !available.length}
        />
        {monthlyVersions && monthlyVersions.length > 1 && (
          <Select
            aria-label={intl.formatMessage({
              id: 'pages.metrics.resultVersion',
            })}
            placeholder={intl.formatMessage({
              id: 'pages.metrics.pickVersion',
            })}
            style={{ minWidth: 300 }}
            value={month?.datasetVersionId}
            options={monthlyVersions.map((entry) => ({
              value: entry.id,
              label: `#${entry.id} · ${entry.version} · ${entry.asOf}`,
            }))}
            onChange={chooseVersion}
          />
        )}
        {!loading && !businessMonth && (
          <Typography.Text type="warning">
            {text(available.length ? 'pickMonth' : 'noMonths')}
          </Typography.Text>
        )}
      </Space>
      <Radio.Group
        aria-label={text('perspective')}
        value={view?.code}
        optionType="button"
        buttonStyle="solid"
        options={catalog.map(({ code }) => ({
          value: code,
          label: text(code),
        }))}
        onChange={({ target }) =>
          selectView(catalog.find((item) => item.code === target.value))
        }
      />
      <Typography.Text type="secondary">{text('scope')}</Typography.Text>
      {selections.length ? (
        <Card size="small" title={text('included.title')}>
          <Space orientation="vertical" style={{ width: '100%' }}>
            {selections.map((selection) => (
              <Space key={selection.key} wrap>
                <Typography.Text>
                  {intl.formatMessage(
                    { id: 'pages.reports.outline.included.result' },
                    {
                      period: selection.result.period ?? '-',
                      code: selection.result.metricCode,
                      result: selection.result.id,
                      version: selection.result.datasetVersionId,
                      scope: selection.result.scopeType,
                      value: selection.result.value ?? '-',
                      unit: selection.result.unit ?? '',
                    },
                  )}
                </Typography.Text>
                <Button
                  type="link"
                  size="small"
                  onClick={() => removeResult(selection.key)}
                >
                  {text('included.withdraw')}
                </Button>
              </Space>
            ))}
            {selectionConflict ? (
              <Alert type="warning" title={text('included.conflict')} />
            ) : null}
          </Space>
        </Card>
      ) : null}
      {view ? (
        <>
          <Space wrap>
            <Select
              allowClear
              value={templateId}
              aria-label={text('template')}
              placeholder={text('template')}
              options={perspectiveTemplates.map((item) => ({
                value: item.id,
                label: `${item.name} v${item.version}`,
              }))}
              onChange={(id) =>
                applyTemplate(
                  perspectiveTemplates.find((item) => item.id === id),
                )
              }
              style={{ width: 240 }}
            />
            {selectedTemplate ? (
              <>
                <Tag>{`${text('templateVersion')} ${selectedTemplate.version}`}</Tag>
                <Button
                  size="small"
                  onClick={() => openTemplateAction('UPDATE')}
                >
                  {text('templateUpdate')}
                </Button>
                <Button
                  size="small"
                  onClick={() => openTemplateAction('SAVE_AS')}
                >
                  {text('templateSaveAs')}
                </Button>
                <Button size="small" onClick={() => void openVersions()}>
                  {text('templateHistory')}
                </Button>
              </>
            ) : null}
            <Button size="small" onClick={() => openTemplateAction('CREATE')}>
              {text('templateCreate')}
            </Button>
          </Space>
          {!loading && month?.datasetVersionId && (
            <OutlineAssistant
              period={month.period}
              datasetVersionId={month.datasetVersionId}
              view={view}
              template={selectedTemplate}
              sections={selected}
              sectionTitles={sectionTitles}
              salesRankings={salesRankings}
              costRankings={costRankings}
              expenseRankings={expenseRankings}
              fields={rankingDimensions}
              onApply={(draft) => {
                setSelected(draft.sections);
                setSectionTitles(draft.sectionTitles);
                setSalesRankings(draft.salesRankings);
                setCostRankings(draft.costRankings ?? []);
                setExpenseRankings(draft.expenseRankings ?? []);
                setEditingSection(draft.sections[0]);
              }}
            />
          )}
          <ChapterChecklist
            view={view}
            selected={selected}
            titles={sectionTitles}
            onChange={changeSelected}
            onMove={moveSection}
            text={text}
          />
          {view.code === 'SALES' && month && selected.length > 0 && (
            <RankingEditor
              fields={rankingFields}
              rules={salesRankings}
              onChange={setSalesRankings}
            />
          )}
          {view.code !== 'SALES' && month && selected.length > 0 && (
            <>
              <CostExpenseRankingEditor
                kind="cost"
                fields={costRankingFields}
                rules={costRankings}
                onChange={setCostRankings}
              />
              <CostExpenseRankingEditor
                kind="expense"
                fields={expenseRankingFields}
                rules={expenseRankings}
                onChange={setExpenseRankings}
              />
            </>
          )}
          {selected.length ? (
            <Space wrap>
              <Select
                aria-label={text('titleSection')}
                value={editingSection}
                options={selected.map((code) => ({
                  value: code,
                  label: intl.formatMessage({
                    id: `pages.reports.section.${code}`,
                  }),
                }))}
                onChange={setEditingSection}
                style={{ width: 180 }}
              />
              <Input
                aria-label={text('chapterTitle')}
                value={
                  editingSection ? (sectionTitles[editingSection] ?? '') : ''
                }
                placeholder={text('chapterTitle')}
                onChange={(event) => {
                  if (!editingSection) return;
                  setSectionTitles((current) => ({
                    ...current,
                    [editingSection]: event.target.value,
                  }));
                }}
                style={{ width: 240 }}
              />
            </Space>
          ) : null}
        </>
      ) : (
        <Typography.Text>{text('pickView')}</Typography.Text>
      )}
      <Space wrap>
        {view && (
          <>
            <Typography.Text>
              {intl.formatMessage(
                { id: 'pages.reports.outline.selected' },
                { count: selected.length, total: view.sections.length },
              )}
            </Typography.Text>
            <Button
              type="link"
              size="small"
              onClick={() => setSelected(view.sections)}
            >
              {intl.formatMessage({ id: 'pages.reports.selectAll' })}
            </Button>
            <Button
              type="link"
              size="small"
              onClick={() => {
                changeSelected([]);
                setSalesRankings([]);
                setCostRankings([]);
                setExpenseRankings([]);
              }}
            >
              {intl.formatMessage({ id: 'pages.reports.clear' })}
            </Button>
          </>
        )}
        <Button
          type="primary"
          disabled={!canConfirm}
          loading={submitting}
          onClick={confirm}
        >
          {text('confirm')}
        </Button>
        {view && !selected.length && (
          <Typography.Text type="warning">
            {text('pickSections')}
          </Typography.Text>
        )}
      </Space>
      {failed && <Alert type="error" title={text('confirmFailed')} />}
      {templateError && (
        <Alert type="error" title={text('templateActionFailed')} />
      )}
      {confirmed && month && (
        <ConfirmedOutline outline={confirmed} titles={sectionTitles}>
          {supportsOrderValue(confirmed) ? (
            <OrderValueReport
              outline={confirmed}
              month={month}
              template={selectedTemplate}
              titles={sectionTitles}
              onSaved={onSaved}
            />
          ) : supportsCostExpense(confirmed) ? (
            <CostExpenseReport
              outline={confirmed}
              month={month}
              template={selectedTemplate}
              titles={sectionTitles}
              onSaved={onSaved}
            />
          ) : (
            <MonthlyReport
              outline={confirmed}
              month={month}
              template={selectedTemplate}
              titles={sectionTitles}
              onSaved={onSaved}
            />
          )}
        </ConfirmedOutline>
      )}
      <Modal
        open={Boolean(templateAction)}
        title={text(
          `template${templateAction === 'UPDATE' ? 'Update' : templateAction === 'SAVE_AS' ? 'SaveAs' : 'Create'}`,
        )}
        okText={text('templateSave')}
        confirmLoading={templateSaving}
        onOk={() => {
          if (templateAction === 'UPDATE' && !diff) {
            void previewUpdate();
          } else {
            void saveTemplate();
          }
        }}
        onCancel={() => {
          setTemplateAction(undefined);
          setTemplateError(false);
          setDiff(undefined);
        }}
      >
        <Input
          aria-label={text('templateName')}
          value={templateName}
          placeholder={text('templateName')}
          onChange={(event) => setTemplateName(event.target.value)}
        />
        {templateAction === 'UPDATE' && diff ? (
          <TemplateDiff diff={diff} text={text} />
        ) : null}
      </Modal>
      <Modal
        open={Boolean(versions)}
        title={text('templateHistory')}
        footer={null}
        onCancel={() => setVersions(undefined)}
      >
        {versionsLoading ? (
          <Typography.Text>{text('loading')}</Typography.Text>
        ) : null}
        <ol>
          {(versions ?? []).map((item) => (
            <li key={item.id}>
              <Typography.Text>{`${item.name} v${item.version}`}</Typography.Text>
              <Button
                type="link"
                size="small"
                onClick={() => {
                  applyTemplate(item);
                  setVersions(undefined);
                }}
              >
                {text('templateUseVersion')}
              </Button>
            </li>
          ))}
        </ol>
      </Modal>
    </Space>
  );
}

function ChapterChecklist({
  view,
  selected,
  titles,
  onChange,
  onMove,
  text,
}: {
  view: ReportPerspective;
  selected: string[];
  titles: Record<string, string>;
  onChange: (sections: string[]) => void;
  onMove: (section: string, offset: number) => void;
  text: (name: string) => string;
}) {
  const intl = useIntl();
  // Keep an edited order on subsequent toggles. Unordered selections still follow the catalog.
  const canonical = view.sections.filter((code) => selected.includes(code));
  const reordered = selected.some((code, index) => code !== canonical[index]);
  const ordered = [
    ...selected,
    ...view.sections.filter((code) => !selected.includes(code)),
  ];
  return (
    <fieldset
      style={{ border: 0, margin: 0, padding: 0 }}
      aria-label={intl.formatMessage({ id: 'pages.reports.outline.title' })}
    >
      <Space orientation="vertical">
        {ordered.map((code) => {
          const checked = selected.includes(code);
          const selectedIndex = selected.indexOf(code);
          return (
            <Space key={code} wrap>
              <Checkbox
                checked={checked}
                onChange={({ target }) =>
                  onChange(
                    (reordered ? ordered : view.sections).filter((item) =>
                      item === code ? target.checked : selected.includes(item),
                    ),
                  )
                }
              >
                {intl.formatMessage({ id: `pages.reports.section.${code}` })}
              </Checkbox>
              {checked && titles[code]?.trim() && (
                <Tag>{titles[code].trim()}</Tag>
              )}
              {checked ? (
                <>
                  <Button
                    type="link"
                    size="small"
                    disabled={selectedIndex === 0}
                    aria-label={text('moveUp')}
                    onClick={() => onMove(code, -1)}
                  >
                    {text('moveUp')}
                  </Button>
                  <Button
                    type="link"
                    size="small"
                    disabled={selectedIndex === selected.length - 1}
                    aria-label={text('moveDown')}
                    onClick={() => onMove(code, 1)}
                  >
                    {text('moveDown')}
                  </Button>
                </>
              ) : null}
              <Typography.Text type="secondary">
                {intl.formatMessage({ id: `pages.reports.basis.${code}` })}
              </Typography.Text>
            </Space>
          );
        })}
      </Space>
    </fieldset>
  );
}

function TemplateDiff({
  diff,
  text,
}: {
  diff: ReportTemplateDiff;
  text: (name: string) => string;
}) {
  return (
    <Space orientation="vertical" style={{ width: '100%', marginTop: 16 }}>
      <Typography.Text>{`${text('templateVersion')} ${diff.currentVersion} → ${diff.proposedVersion}`}</Typography.Text>
      <Typography.Text>{`${text('addedSections')}: ${diff.addedSections.length}`}</Typography.Text>
      <Typography.Text>{`${text('removedSections')}: ${diff.removedSections.length}`}</Typography.Text>
      {diff.orderChanged ? (
        <Typography.Text>{text('orderChanged')}</Typography.Text>
      ) : null}
    </Space>
  );
}

function ConfirmedOutline({
  outline,
  titles,
  children,
}: {
  outline: ReportOutlineRequest;
  titles: Record<string, string>;
  children: React.ReactNode;
}) {
  const intl = useIntl();
  return (
    <section
      aria-label={intl.formatMessage({ id: 'pages.reports.outline.confirmed' })}
    >
      <Typography.Text strong>
        {intl.formatMessage(
          { id: 'pages.reports.outline.summary' },
          {
            period: outline.period,
            view: intl.formatMessage({
              id: `pages.reports.outline.${outline.perspective}`,
            }),
            count: outline.sections.length,
          },
        )}
      </Typography.Text>
      <ol>
        {outline.sections.map((code) => (
          <li key={code}>
            {titles[code]?.trim() ||
              intl.formatMessage({ id: `pages.reports.section.${code}` })}
          </li>
        ))}
      </ol>
      {[
        ...(outline.salesRankings ?? []),
        ...(outline.costRankings ?? []),
        ...(outline.expenseRankings ?? []),
      ].map((rule) => (
        <div key={`${rule.dimension}:${rule.metricCode}`}>
          <RankingSummary rule={rule} period={outline.period} />
        </div>
      ))}
      {children || (
        <Typography.Text type="secondary">
          {intl.formatMessage({
            id:
              outline.salesRankings?.length ||
              outline.costRankings?.length ||
              outline.expenseRankings?.length
                ? 'pages.reports.rank.generationHint'
                : 'pages.reports.outline.notGenerated',
          })}
        </Typography.Text>
      )}
    </section>
  );
}

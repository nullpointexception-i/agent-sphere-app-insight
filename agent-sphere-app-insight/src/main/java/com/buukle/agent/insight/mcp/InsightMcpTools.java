package com.buukle.agent.insight.mcp;

import com.buukle.agent.insight.mcp.McpAuthService.McpIdentity;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.finding.dto.EvidenceVO;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.action.dto.ActionVO;
import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.metric.dto.MetricDefinitionVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.dto.OverviewVO;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.metric.service.OverviewService;
import com.buukle.agent.insight.module.object.dto.ObjectTraceVO;
import com.buukle.agent.insight.module.object.entity.InsightObjectRef;
import com.buukle.agent.insight.module.object.service.ObjectTraceService;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.service.ReportService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.PackBindingStatus;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import io.modelcontextprotocol.common.McpTransportContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only insight tools exposed over MCP.
 *
 * <p>Tool names are global; identity always comes from the forwarded AgentSphere token in the MCP
 * transport context, never from model-provided arguments.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InsightMcpTools {

    private static final String TOOL_LIST_VERSIONS = "insight_list_versions";
    private static final String TOOL_LIST_METRICS = "insight_list_metrics";
    private static final String TOOL_OVERVIEW = "insight_overview";
    private static final String TOOL_QUERY_METRIC = "insight_query_metric";
    private static final String TOOL_LIST_FINDINGS = "insight_list_findings";
    private static final String TOOL_GET_EVIDENCE = "insight_get_evidence";
    private static final String TOOL_LIST_ACTIONS = "insight_list_actions";
    private static final String TOOL_GET_OBJECT = "insight_get_object";
    private static final String TOOL_GET_RELATIONS = "insight_get_relations";
    private static final String TOOL_GET_REPORT = "insight_get_report";
    private static final int VERSION_LIST_LIMIT = 20;

    private final McpAuthService authService;
    private final DatasetService datasetService;
    private final MetricQueryService metricQueryService;
    private final MetricResultService metricResultService;
    private final PackBindingService packBindingService;
    private final OverviewService overviewService;
    private final FindingService findingService;
    private final ActionService actionService;
    private final ObjectTraceService objectTraceService;
    private final ReportService reportService;

    @McpTool(name = TOOL_LIST_VERSIONS,
            description = "List the tenant's dataset versions. Call this first when you need to know "
                    + "what data exists; the newest metric-mapped version is used when a tool omits "
                    + "datasetVersionId.",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public List<DatasetVersionVO> listVersions(McpTransportContext context) {
        McpIdentity identity = authService.authenticate(context);
        return datasetService.versions(identity.tenantId(), null)
                .stream()
                .limit(VERSION_LIST_LIMIT)
                .toList();
    }

    @McpTool(name = TOOL_LIST_METRICS,
            description = "List registered metrics (code, name, unit, aggregation) available for "
                    + "this tenant.",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public List<MetricDefinitionVO> listMetrics(McpTransportContext context) {
        McpIdentity identity = authService.authenticate(context);
        return metricQueryService.definitions(identity.tenantId());
    }

    @McpTool(name = TOOL_OVERVIEW,
            description = "Read the first-screen overview: headline metrics and rule findings for "
                    + "one dataset version (latest metric-mapped version by default).",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public OverviewVO overview(
            McpTransportContext context,
            @McpToolParam(description = "Dataset version id; omit to use the latest version",
                    required = false) Long datasetVersionId,
            @McpToolParam(description = "Reporting period such as 2026-10; omit to derive it",
                    required = false) String period) {
        McpIdentity identity = authService.authenticate(context);
        return overviewService.overview(
                resolveVersionId(datasetVersionId, identity), identity.tenantId(), period);
    }

    @McpTool(name = TOOL_QUERY_METRIC,
            description = "Read a verified current metric result for one dataset version (latest "
                    + "metric-mapped version by default).",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public MetricResultVO queryMetric(
            McpTransportContext context,
            @McpToolParam(description = "Current metric code, for example SALES_REVENUE or AOV",
                    required = true)
            String metricCode,
            @McpToolParam(description = "Dataset version id; omit to use the latest version",
                    required = false) Long datasetVersionId) {
        McpIdentity identity = authService.authenticate(context);
        Long versionId = resolveVersionId(datasetVersionId, identity);
        List<PackBindingVO> active = activePacks(identity.tenantId());
        if (active.size() != 1) {
            throw new IllegalArgumentException("a single active metric pack is required");
        }
        DatasetVersionVO version = datasetService.version(versionId, identity.tenantId());
        PackMetricResultVO result = metricResultService.performance(identity.tenantId(),
                        active.getFirst().packCode(), versionId, version.businessMonth(),
                        MetricResultService.SCOPE_ALL, null, metricCode).stream()
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "verified metric result not found: " + metricCode));
        return new MetricResultVO(result.metricCode(), result.unit(), result.value(),
                result.datasetVersionId(), version.version(),
                result.asOf() == null ? null : result.asOf().toString(),
                version.rowCount() == null ? 0L : version.rowCount());
    }

    @McpTool(name = TOOL_LIST_FINDINGS,
            description = "List rule findings for one dataset version (latest metric-mapped "
                    + "version by default).",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public List<FindingVO> listFindings(
            McpTransportContext context,
            @McpToolParam(description = "Dataset version id; omit to use the latest version",
                    required = false) Long datasetVersionId,
            @McpToolParam(description = "Only findings of this rule", required = false)
            String ruleId,
            @McpToolParam(description = "Only findings with this status", required = false)
            String status) {
        McpIdentity identity = authService.authenticate(context);
        List<FindingVO> findings = new ArrayList<>(findingService.findings(
                resolveVersionId(datasetVersionId, identity), identity.tenantId()));
        if (StringUtils.hasText(ruleId)) {
            findings.removeIf(item -> !ruleId.equalsIgnoreCase(item.ruleId()));
        }
        if (StringUtils.hasText(status)) {
            findings.removeIf(item -> !status.equalsIgnoreCase(item.status()));
        }
        return findings;
    }

    @McpTool(name = TOOL_GET_EVIDENCE,
            description = "Read the evidence chain for one finding, including source records, "
                    + "business object keys and recalculation snapshots.",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public List<EvidenceVO> getEvidence(
            McpTransportContext context,
            @McpToolParam(description = "Finding id", required = true) Long findingId) {
        McpIdentity identity = authService.authenticate(context);
        return findingService.evidence(findingId, identity.tenantId());
    }

    @McpTool(name = TOOL_LIST_ACTIONS,
            description = "List improvement actions with decision, execution and effect status.",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public List<ActionVO> listActions(
            McpTransportContext context,
            @McpToolParam(description = "Optional legacy action status filter", required = false)
            String status) {
        McpIdentity identity = authService.authenticate(context);
        return actionService.list(identity.tenantId(), status);
    }

    @McpTool(name = TOOL_GET_OBJECT,
            description = "Resolve one business object by pack, type and key.",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public InsightObjectRef getObject(
            McpTransportContext context,
            @McpToolParam(description = "Pack code", required = true) String packCode,
            @McpToolParam(description = "Object type code", required = true) String typeCode,
            @McpToolParam(description = "Business object key", required = true) String objectKey) {
        McpIdentity identity = authService.authenticate(context);
        return objectTraceService.findRef(identity.tenantId(), packCode, typeCode, objectKey);
    }

    @McpTool(name = TOOL_GET_RELATIONS,
            description = "Read incoming and outgoing relations for one business object.",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public ObjectTraceVO getRelations(
            McpTransportContext context,
            @McpToolParam(description = "Pack code", required = true) String packCode,
            @McpToolParam(description = "Object type code", required = true) String typeCode,
            @McpToolParam(description = "Business object key", required = true) String objectKey) {
        McpIdentity identity = authService.authenticate(context);
        return objectTraceService.trace(identity.tenantId(), packCode, typeCode, objectKey);
    }

    @McpTool(name = TOOL_GET_REPORT,
            description = "Read a stored report with its JSON body.",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false))
    public ReportVO getReport(
            McpTransportContext context,
            @McpToolParam(description = "Report id", required = true) Long reportId) {
        McpIdentity identity = authService.authenticate(context);
        return reportService.get(reportId, identity.tenantId());
    }

    private List<PackBindingVO> activePacks(Long tenantId) {
        return packBindingService.list(tenantId).stream()
                .filter(binding -> PackBindingStatus.ACTIVE.name().equals(binding.status()))
                .toList();
    }

    private Long resolveVersionId(Long datasetVersionId, McpIdentity identity) {
        if (datasetVersionId != null) {
            return datasetVersionId;
        }
        DatasetVersion latest = metricQueryService.latestQueryable(identity.tenantId());
        if (latest == null) {
            throw new IllegalArgumentException("no dataset version is available for this tenant");
        }
        return latest.getId();
    }
}

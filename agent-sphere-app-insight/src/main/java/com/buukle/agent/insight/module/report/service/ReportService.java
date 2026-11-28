package com.buukle.agent.insight.module.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.report.dto.ReportCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds a minimal report artifact from executable metrics. */
@Service
public class ReportService {

    private static final String DEFAULT_SCOPE = "ALL";
    private static final String STATUS_DRAFT = "DRAFT";
    private static final int LIST_LIMIT = 50;
    private static final List<String> METRIC_CODES = List.of("REV", "GM", "CONTRIB", "OTD");

    private final ReportMapper reportMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final MetricQueryService metricQueryService;
    private final ObjectMapper objectMapper;

    public ReportService(ReportMapper reportMapper, DatasetVersionMapper datasetVersionMapper,
                         MetricQueryService metricQueryService, ObjectMapper objectMapper) {
        this.reportMapper = reportMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.metricQueryService = metricQueryService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ReportVO create(ReportCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.period()) || tenantId == null) {
            throw new IllegalArgumentException("period and tenant are required");
        }
        String period = request.period().trim();
        try {
            YearMonth.parse(period);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("period must be yyyy-MM");
        }
        String scope = StringUtils.hasText(request.scope()) ? request.scope().trim() : DEFAULT_SCOPE;
        String versionLabel = datasetVersion(request.datasetVersionId(), tenantId);
        List<ReportMetric> metrics = new ArrayList<>();
        for (String code : METRIC_CODES) {
            try {
                MetricResultVO result = metricQueryService.query(
                        code, request.datasetVersionId(), tenantId);
                metrics.add(new ReportMetric(result.code(), result.unit(), result.value()));
            } catch (IllegalArgumentException ignored) {
                // A metric without a mapped field is omitted from this report.
            }
        }
        String body;
        try {
            body = objectMapper.writeValueAsString(
                    new ReportBody(period, versionLabel, metrics));
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to build report body");
        }
        Report report = new Report();
        report.setTenantId(tenantId);
        report.setDatasetVersionId(request.datasetVersionId());
        report.setPeriod(period);
        report.setScope(scope);
        report.setStatus(STATUS_DRAFT);
        report.setJsonBody(body);
        report.setHtmlBody(renderHtml(period, versionLabel, metrics));
        report.setCreatedBy(userId);
        report.setCreatedByName(username);
        report.setCreatedAt(LocalDateTime.now());
        reportMapper.insert(report);
        return toVO(report, versionLabel);
    }

    public List<ReportVO> list(Long tenantId, String period) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        List<Report> reports = reportMapper.selectList(Wrappers.<Report>lambdaQuery()
                .eq(Report::getTenantId, tenantId)
                .eq(Report::getDeleteFlag, false)
                .eq(StringUtils.hasText(period), Report::getPeriod,
                        period == null ? null : period.trim())
                .orderByDesc(Report::getId)
                .last("LIMIT " + LIST_LIMIT));
        Map<Long, String> versionLabels = versionLabels(
                reports.stream().map(Report::getDatasetVersionId).toList(), tenantId);
        return reports.stream()
                .map(report -> new ReportVO(report.getId(), report.getPeriod(),
                        report.getScope(), report.getStatus(),
                        versionLabels.get(report.getDatasetVersionId()), null,
                        report.getCreatedAt()))
                .toList();
    }

    public ReportVO get(Long id, Long tenantId) {
        Report report = require(id, tenantId);
        return toVO(report, datasetVersion(report.getDatasetVersionId(), tenantId, false));
    }

    public String html(Long id, Long tenantId) {
        Report report = require(id, tenantId);
        if (StringUtils.hasText(report.getHtmlBody())) {
            return report.getHtmlBody();
        }
        return "<!doctype html><html><body><pre>"
                + escape(report.getJsonBody()) + "</pre></body></html>";
    }

    private Report require(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("id and tenant are required");
        }
        Report report = reportMapper.selectOne(Wrappers.<Report>lambdaQuery()
                .eq(Report::getId, id)
                .eq(Report::getTenantId, tenantId)
                .eq(Report::getDeleteFlag, false));
        if (report == null) {
            throw new IllegalArgumentException("report not found");
        }
        return report;
    }

    private Map<Long, String> versionLabels(Collection<Long> ids, Long tenantId) {
        List<Long> distinct = ids.stream().filter(id -> id != null).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> labels = new HashMap<>();
        for (DatasetVersion version : datasetVersionMapper.selectBatchIds(distinct)) {
            if (version != null && tenantId.equals(version.getTenantId())) {
                labels.put(version.getId(), version.getVersion());
            }
        }
        return labels;
    }

    private String datasetVersion(Long datasetVersionId, Long tenantId) {
        return datasetVersion(datasetVersionId, tenantId, true);
    }

    private String datasetVersion(Long datasetVersionId, Long tenantId, boolean required) {
        if (datasetVersionId == null) {
            if (required) {
                throw new IllegalArgumentException("datasetVersionId is required");
            }
            return null;
        }
        DatasetVersion version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, datasetVersionId)
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            if (required) {
                throw new IllegalArgumentException("dataset version not found");
            }
            return null;
        }
        return version.getVersion();
    }

    private static ReportVO toVO(Report report, String versionLabel) {
        return new ReportVO(report.getId(), report.getPeriod(), report.getScope(),
                report.getStatus(), versionLabel, report.getJsonBody(), report.getCreatedAt());
    }

    private static String renderHtml(String period, String version, List<ReportMetric> metrics) {
        StringBuilder html = new StringBuilder();
        html.append("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<title>Operations report</title>")
                .append("<style>body{font-family:system-ui,sans-serif;margin:24px;color:#222}")
                .append("table{border-collapse:collapse;min-width:420px}")
                .append("th,td{border:1px solid #ddd;padding:8px 12px;text-align:left}")
                .append("th{background:#fafafa}</style></head><body>")
                .append("<h1>Operations report</h1>")
                .append("<p>Period: ").append(escape(period))
                .append(" · Dataset: ").append(escape(version == null ? "-" : version))
                .append("</p>")
                .append("<table><thead><tr><th>Metric</th><th>Value</th><th>Unit</th></tr></thead><tbody>");
        for (ReportMetric metric : metrics) {
            html.append("<tr><td>").append(escape(metric.code()))
                    .append("</td><td>").append(metric.value() == null ? "-" : metric.value())
                    .append("</td><td>").append(escape(metric.unit()))
                    .append("</td></tr>");
        }
        html.append("</tbody></table>")
                .append("<p style=\"color:#888;font-size:12px\">")
                .append("Generated from imported data. Verify metric definitions and evidence before use.")
                .append("</p></body></html>");
        return html.toString();
    }

    private static String escape(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value);
    }

    private record ReportMetric(String code, String unit, BigDecimal value) {
    }

    private record ReportBody(String period, String datasetVersion, List<ReportMetric> metrics) {
    }
}

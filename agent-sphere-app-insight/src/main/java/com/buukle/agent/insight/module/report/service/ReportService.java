package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/** Read access to generated reports; history only serves new-catalog snapshots. */
@Service
public class ReportService {

    private static final int HISTORY_LIMIT = 50;

    /** Snapshot columns stay out of history queries; bodies load by id only. */
    private static final Set<String> HISTORY_EXCLUDED_COLUMNS = Set.of("json_body", "html_body");

    private final ReportMapper mapper;

    public ReportService(ReportMapper mapper) {
        this.mapper = mapper;
    }

    /** History list, newest first, optionally filtered by period and perspective. */
    @Transactional(readOnly = true)
    public List<ReportVO> list(Long tenant, String period, String perspective) {
        var query = Wrappers.<Report>lambdaQuery()
                .select(Report.class, info -> !HISTORY_EXCLUDED_COLUMNS.contains(info.getColumn()))
                .eq(Report::getTenantId, tenant)
                .eq(Report::getDeleteFlag, false)
                .orderByDesc(Report::getId)
                .last("LIMIT " + HISTORY_LIMIT);
        if (period != null && !period.isBlank()) {
            query.eq(Report::getPeriod, period);
        }
        if (perspective != null && !perspective.isBlank()) {
            query.eq(Report::getPerspective, perspective);
        }
        return mapper.selectList(query).stream().map(this::toVO).toList();
    }

    /** One report by id, tenant-scoped. */
    @Transactional(readOnly = true)
    public ReportVO get(Long id, Long tenant) {
        Report report = mapper.selectOne(Wrappers.<Report>lambdaQuery()
                .eq(Report::getId, id).eq(Report::getTenantId, tenant)
                .eq(Report::getDeleteFlag, false));
        if (report == null) {
            throw new IllegalArgumentException("report not found");
        }
        return toVO(report);
    }

    /** Metadata plus the frozen snapshot body; the UI renders chapters from it. */
    public ReportVO toVO(Report report) {
        return new ReportVO(report.getId(), report.getPeriod(), report.getPerspective(),
                report.getScope(), report.getStatus(), report.getDatasetVersionId(),
                report.getTemplateName(), report.getJsonBody(), report.getCreatedAt(),
                report.getCreatedByName());
    }
}

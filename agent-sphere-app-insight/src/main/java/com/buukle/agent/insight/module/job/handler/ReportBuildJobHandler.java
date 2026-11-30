package com.buukle.agent.insight.module.job.handler;

import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.service.JobHandler;
import com.buukle.agent.insight.module.job.service.JobTypes;
import com.buukle.agent.insight.module.report.dto.ReportCreateDTO;
import com.buukle.agent.insight.module.report.service.ReportService;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Builds and stores an operations report. */
@Component
public class ReportBuildJobHandler implements JobHandler {

    private final ReportService reportService;

    public ReportBuildJobHandler(ReportService reportService) {
        this.reportService = reportService;
    }

    @Override
    public String type() {
        return JobTypes.REPORT_BUILD;
    }

    @Override
    public void execute(Job job, JobPayload payload) {
        if (payload == null || payload.datasetVersionId() == null) {
            throw new IllegalArgumentException("datasetVersionId is required");
        }
        if (!StringUtils.hasText(payload.period())) {
            throw new IllegalArgumentException("period is required");
        }
        reportService.create(new ReportCreateDTO(payload.period(),
                        payload.datasetVersionId(), payload.scope(), null, null, null),
                job.getTenantId(), job.getCreatedBy(), job.getCreatedByName());
    }
}

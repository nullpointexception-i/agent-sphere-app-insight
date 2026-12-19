package com.buukle.agent.insight.module.job.handler;

import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.service.JobHandler;
import com.buukle.agent.insight.module.job.service.JobTypes;
import com.buukle.agent.insight.module.report.service.MonthlyReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MonthlyReportJobHandler implements JobHandler {
    private final MonthlyReportService monthly;

    @Override
    public String type() {
        return JobTypes.MONTHLY_REPORT;
    }

    @Override
    public void execute(Job job, JobPayload payload) {
        monthly.generate(payload.reportId(), job.getTenantId(), job.getCreatedBy(), job.getId());
    }
}

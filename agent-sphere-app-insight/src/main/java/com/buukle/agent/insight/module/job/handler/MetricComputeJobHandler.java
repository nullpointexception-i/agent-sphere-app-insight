package com.buukle.agent.insight.module.job.handler;

import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.service.JobHandler;
import com.buukle.agent.insight.module.job.service.JobTypes;
import com.buukle.agent.insight.module.metric.service.LedgerComputeService;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Recomputes the operations-ledger metrics for one released business month. */
@Component
public class MetricComputeJobHandler implements JobHandler {

    private final LedgerComputeService computeService;

    public MetricComputeJobHandler(LedgerComputeService computeService) {
        this.computeService = computeService;
    }

    @Override
    public String type() {
        return JobTypes.METRIC_COMPUTE;
    }

    @Override
    public void execute(Job job, JobPayload payload) {
        if (payload == null || !StringUtils.hasText(payload.period())) {
            throw new IllegalArgumentException("business month is required");
        }
        computeService.compute(job.getTenantId(), payload.period(),
                job.getCreatedBy(), job.getCreatedByName());
    }
}

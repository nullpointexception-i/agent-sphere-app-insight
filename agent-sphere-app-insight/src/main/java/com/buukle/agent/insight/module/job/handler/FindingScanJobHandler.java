package com.buukle.agent.insight.module.job.handler;

import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.service.JobHandler;
import com.buukle.agent.insight.module.job.service.JobTypes;
import org.springframework.stereotype.Component;

/** Runs a rule scan for one dataset version. */
@Component
public class FindingScanJobHandler implements JobHandler {

    private final FindingService findingService;

    public FindingScanJobHandler(FindingService findingService) {
        this.findingService = findingService;
    }

    @Override
    public String type() {
        return JobTypes.FINDING_SCAN;
    }

    @Override
    public void execute(Job job, JobPayload payload) {
        Long datasetVersionId = payload == null ? null : payload.datasetVersionId();
        if (datasetVersionId == null) {
            throw new IllegalArgumentException("datasetVersionId is required");
        }
        findingService.scan(datasetVersionId, job.getTenantId(),
                job.getCreatedBy(), job.getCreatedByName());
    }
}

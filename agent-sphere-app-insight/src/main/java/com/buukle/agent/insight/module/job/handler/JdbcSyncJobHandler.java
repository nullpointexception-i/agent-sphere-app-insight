package com.buukle.agent.insight.module.job.handler;

import com.buukle.agent.insight.module.datasource.service.JdbcSyncService;
import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.service.JobHandler;
import com.buukle.agent.insight.module.job.service.JobTypes;
import org.springframework.stereotype.Component;

/** Copies one JDBC table into a new dataset version. */
@Component
public class JdbcSyncJobHandler implements JobHandler {

    private final JdbcSyncService jdbcSyncService;

    public JdbcSyncJobHandler(JdbcSyncService jdbcSyncService) {
        this.jdbcSyncService = jdbcSyncService;
    }

    @Override
    public String type() {
        return JobTypes.JDBC_SYNC;
    }

    @Override
    public void execute(Job job, JobPayload payload) {
        Long datasourceId = payload == null ? null : payload.datasourceId();
        if (datasourceId == null) {
            throw new IllegalArgumentException("datasourceId is required");
        }
        jdbcSyncService.sync(datasourceId, job.getTenantId(),
                job.getCreatedBy(), job.getCreatedByName());
    }
}

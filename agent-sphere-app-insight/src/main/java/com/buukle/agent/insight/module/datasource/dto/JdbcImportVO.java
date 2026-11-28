package com.buukle.agent.insight.module.datasource.dto;

import com.buukle.agent.insight.module.job.dto.JobVO;

/** Result of registering a JDBC data source and enqueuing its first sync. */
public record JdbcImportVO(Long datasourceId, JobVO job) {
}

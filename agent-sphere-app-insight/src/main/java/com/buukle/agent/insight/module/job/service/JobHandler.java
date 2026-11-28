package com.buukle.agent.insight.module.job.service;

import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;

/** Executes one supported job type in a bounded worker. */
public interface JobHandler {

    String type();

    void execute(Job job, JobPayload payload);
}

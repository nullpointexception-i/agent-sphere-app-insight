package com.buukle.agent.insight.module.job.service;

import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Polls the database queue and runs claimed jobs on a bounded pool. */
@Component
public class JobExecutor {

    private static final Logger log = LoggerFactory.getLogger(JobExecutor.class);
    private static final int CLAIM_BATCH = 2;
    private static final int MAX_ERROR_LENGTH = 1900;
    private static final String UNKNOWN_WORKER = "insight-api";

    private final JobService jobService;
    private final Map<String, JobHandler> handlers;
    private final ObjectMapper objectMapper;
    private final ThreadPoolTaskExecutor jobPool;
    private final String workerId;

    public JobExecutor(JobService jobService, List<JobHandler> handlers,
                       ObjectMapper objectMapper, ThreadPoolTaskExecutor jobPool) {
        this.jobService = jobService;
        this.handlers = handlers.stream()
                .collect(Collectors.toMap(JobHandler::type, Function.identity()));
        this.objectMapper = objectMapper;
        this.jobPool = jobPool;
        this.workerId = resolveWorkerId();
    }

    @Scheduled(fixedDelayString = "${insight.job.poll-interval-ms:3000}")
    public void poll() {
        if (jobPool.getActiveCount() >= jobPool.getMaxPoolSize()) {
            return;
        }
        List<Job> jobs = jobService.claim(workerId, CLAIM_BATCH);
        for (Job job : jobs) {
            jobPool.execute(() -> run(job));
        }
    }

    private void run(Job job) {
        JobHandler handler = handlers.get(job.getType());
        if (handler == null) {
            jobService.fail(job.getId(), "no handler for " + job.getType());
            return;
        }
        if (jobService.isCancelled(job.getId())) {
            return;
        }
        try {
            JobPayload payload = StringUtils.hasText(job.getPayload())
                    ? objectMapper.readValue(job.getPayload(), JobPayload.class)
                    : null;
            handler.execute(job, payload);
            jobService.succeed(job.getId(), "completed");
        } catch (Exception e) {
            log.warn("job {} failed: {}", job.getId(), e.getMessage());
            jobService.fail(job.getId(), truncate(e.getMessage()));
        }
    }

    private static String truncate(String message) {
        if (message == null) {
            return "job failed";
        }
        return message.length() <= MAX_ERROR_LENGTH
                ? message : message.substring(0, MAX_ERROR_LENGTH);
    }

    private static String resolveWorkerId() {
        String host = System.getenv("HOSTNAME");
        return StringUtils.hasText(host) ? host : UNKNOWN_WORKER;
    }
}

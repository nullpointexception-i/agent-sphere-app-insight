package com.buukle.agent.insight.module.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.job.dto.JobCreateDTO;
import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.dto.JobVO;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.mapper.JobMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Durable job queue backed by Postgres and {@code FOR UPDATE SKIP LOCKED}. */
@Service
public class JobService {

    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final int LIST_LIMIT = 50;
    private static final int CLAIM_TTL_SECONDS = 120;

    private final JobMapper jobMapper;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher events;

    public JobService(JobMapper jobMapper, ObjectMapper objectMapper,
                      ApplicationEventPublisher events) {
        this.jobMapper = jobMapper;
        this.objectMapper = objectMapper;
        this.events = events;
    }

    public record MonthlyReportCancelledEvent(Long tenantId, Long jobId) { }

    public JobVO create(JobCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.type())) {
            throw new IllegalArgumentException("job type is required");
        }
        String type = request.type().trim().toUpperCase();
        if (!JobTypes.ALL.contains(type)) {
            throw new IllegalArgumentException("unsupported job type: " + request.type());
        }
        String idempotencyKey = StringUtils.hasText(request.idempotencyKey())
                ? request.idempotencyKey().trim() : null;
        if (idempotencyKey != null) {
            Job existing = jobMapper.selectOne(Wrappers.<Job>lambdaQuery()
                    .eq(Job::getIdempotencyKey, idempotencyKey));
            if (existing != null) {
                return toVO(existing);
            }
        }
        Job job = new Job();
        job.setTenantId(tenantId);
        job.setType(type);
        job.setStatus(JobStatuses.QUEUED);
        job.setPayload(payload(request));
        job.setProgress(0);
        job.setIdempotencyKey(idempotencyKey);
        job.setAttempts(0);
        job.setMaxAttempts(DEFAULT_MAX_ATTEMPTS);
        job.setCreatedBy(userId);
        job.setCreatedByName(username);
        job.setCreatedAt(LocalDateTime.now());
        jobMapper.insert(job);
        return toVO(job);
    }

    /**
     * Only the verified monthly report entry can enqueue a frozen report. No caller credentials in
     * the queue: the snapshot carries the SSO subject and task ids, so any worker can claim and
     * resume the generation after a restart.
     */
    public Long enqueueMonthlyReport(Long reportId, Long tenantId, Long userId, String username) {
        Job job = new Job();
        job.setTenantId(tenantId);
        job.setType(JobTypes.MONTHLY_REPORT);
        job.setStatus(JobStatuses.QUEUED);
        job.setPayload(objectMapper.createObjectNode().put("reportId", reportId).toString());
        job.setMaxAttempts(1);
        job.setCreatedBy(userId);
        job.setCreatedByName(username);
        jobMapper.insert(job);
        return job.getId();
    }

    /** Enqueues a ledger metric recomputation for a released business month. */
    public Long enqueueMetricCompute(String period, Long releaseId, Long tenantId,
                                     Long userId, String username) {
        Job job = new Job();
        job.setTenantId(tenantId);
        job.setType(JobTypes.METRIC_COMPUTE);
        job.setStatus(JobStatuses.QUEUED);
        job.setPayload(objectMapper.createObjectNode()
                .put("period", period).put("datasetVersionId", releaseId).toString());
        job.setMaxAttempts(1);
        job.setCreatedBy(userId);
        job.setCreatedByName(username);
        jobMapper.insert(job);
        return job.getId();
    }

    public List<JobVO> list(Long tenantId, String status) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return jobMapper.selectList(Wrappers.<Job>lambdaQuery()
                        .eq(Job::getTenantId, tenantId)
                        .eq(StringUtils.hasText(status), Job::getStatus,
                                status == null ? null : status.trim().toUpperCase())
                        .orderByDesc(Job::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream().map(JobService::toVO).toList();
    }

    public JobVO get(Long id, Long tenantId) {
        return toVO(require(id, tenantId));
    }

    @Transactional
    public JobVO cancel(Long id, Long tenantId) {
        Job job = require(id, tenantId);
        if (!JobStatuses.ACTIVE.contains(job.getStatus())) {
            throw new IllegalArgumentException("job is already finished");
        }
        if (JobTypes.MONTHLY_REPORT.equals(job.getType())) {
            events.publishEvent(new MonthlyReportCancelledEvent(tenantId, id));
        }
        job.setStatus(JobStatuses.CANCELLED);
        job.setFinishedAt(LocalDateTime.now());
        jobMapper.updateById(job);
        return toVO(job);
    }

    /** Claims queued jobs for this worker inside one transaction. */
    @Transactional
    public List<Job> claim(String workerId, int limit) {
        jobMapper.releaseStale();
        List<Long> ids = jobMapper.selectClaimableIds(limit);
        LocalDateTime now = LocalDateTime.now();
        return ids.stream().map(id -> {
            Job job = jobMapper.selectById(id);
            job.setStatus(JobStatuses.RUNNING);
            job.setLockedBy(workerId);
            job.setLockedUntil(now.plusSeconds(CLAIM_TTL_SECONDS));
            job.setAttempts((job.getAttempts() == null ? 0 : job.getAttempts()) + 1);
            job.setStartedAt(now);
            job.setProgress(0);
            jobMapper.updateById(job);
            return job;
        }).toList();
    }

    public boolean isCancelled(Long id) {
        Job job = jobMapper.selectById(id);
        return job == null || JobStatuses.CANCELLED.equals(job.getStatus());
    }

    /** Extends the claim lock while a long-running handler waits on external work. */
    public void heartbeat(Long id) {
        Job job = jobMapper.selectById(id);
        if (job == null || !JobStatuses.RUNNING.equals(job.getStatus())) {
            return;
        }
        job.setLockedUntil(LocalDateTime.now().plusSeconds(CLAIM_TTL_SECONDS));
        jobMapper.updateById(job);
    }

    public void progress(Long id, int progress, String message) {
        Job job = jobMapper.selectById(id);
        if (job == null) {
            return;
        }
        job.setProgress(Math.max(0, Math.min(100, progress)));
        job.setMessage(message);
        job.setLockedUntil(LocalDateTime.now().plusSeconds(CLAIM_TTL_SECONDS));
        jobMapper.updateById(job);
    }

    public void succeed(Long id, String message) {
        Job job = jobMapper.selectById(id);
        if (job == null || JobStatuses.CANCELLED.equals(job.getStatus())) {
            return;
        }
        job.setStatus(JobStatuses.SUCCEEDED);
        job.setProgress(100);
        job.setMessage(message);
        job.setFinishedAt(LocalDateTime.now());
        job.setLockedBy(null);
        job.setLockedUntil(null);
        jobMapper.updateById(job);
    }

    public void fail(Long id, String error) {
        Job job = jobMapper.selectById(id);
        if (job == null || JobStatuses.CANCELLED.equals(job.getStatus())) {
            return;
        }
        int attempts = job.getAttempts() == null ? 0 : job.getAttempts();
        int maxAttempts = job.getMaxAttempts() == null ? DEFAULT_MAX_ATTEMPTS : job.getMaxAttempts();
        job.setErrorMessage(error);
        job.setLockedBy(null);
        job.setLockedUntil(null);
        if (attempts < maxAttempts) {
            job.setStatus(JobStatuses.QUEUED);
        } else {
            job.setStatus(JobStatuses.FAILED);
            job.setFinishedAt(LocalDateTime.now());
        }
        jobMapper.updateById(job);
    }

    private Job require(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("jobId and tenant are required");
        }
        Job job = jobMapper.selectOne(Wrappers.<Job>lambdaQuery()
                .eq(Job::getId, id)
                .eq(Job::getTenantId, tenantId));
        if (job == null) {
            throw new IllegalArgumentException("job not found");
        }
        return job;
    }

    private String payload(JobCreateDTO request) {
        try {
            return objectMapper.writeValueAsString(new JobPayload(
                    request.datasetVersionId(), request.period(),
                    request.scope(), request.datasourceId(),
                    request.batchId(), request.importFileId(),
                    request.importAllSheets(), request.packCode(),
                    request.autoBindPack()));
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize job payload");
        }
    }

    private static JobVO toVO(Job job) {
        return new JobVO(job.getId(), job.getType(), job.getStatus(), job.getProgress(),
                job.getMessage(), job.getAttempts(), job.getMaxAttempts(),
                job.getErrorMessage(), job.getCreatedAt(), job.getStartedAt(),
                job.getFinishedAt());
    }
}

package com.buukle.agent.insight.module.job.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.job.dto.JobCreateDTO;
import com.buukle.agent.insight.module.job.dto.JobVO;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/jobs")
public class JobController {

    private static final int BAD_REQUEST = 400;

    private final JobService jobService;
    private final AuditService auditService;

    public JobController(JobService jobService, AuditService auditService) {
        this.jobService = jobService;
        this.auditService = auditService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<JobVO>> create(
            @Valid @RequestBody JobCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            JobVO job = jobService.create(request,
                    claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.JOB_CREATE, "JOB", String.valueOf(job.id()),
                    java.util.Map.of("type", job.type()));
            return ResponseEntity.ok(ApiResponse.ok(job));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<JobVO>>> list(
            @RequestParam(required = false) String status,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    jobService.list(claims.tenantId(), status)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<JobVO>> detail(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    jobService.get(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<JobVO>> cancel(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            JobVO job = jobService.cancel(id, claims.tenantId());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.JOB_CANCEL, "JOB", String.valueOf(id),
                    java.util.Map.of("status", job.status()));
            return ResponseEntity.ok(ApiResponse.ok(job));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

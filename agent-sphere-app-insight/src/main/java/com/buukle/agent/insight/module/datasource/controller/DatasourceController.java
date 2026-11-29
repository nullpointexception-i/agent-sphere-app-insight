package com.buukle.agent.insight.module.datasource.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.datasource.dto.DatasourceVO;
import com.buukle.agent.insight.module.datasource.dto.JdbcDatasourceDTO;
import com.buukle.agent.insight.module.datasource.dto.JdbcImportVO;
import com.buukle.agent.insight.module.datasource.service.DatasourceService;
import com.buukle.agent.insight.module.datasource.service.JdbcDatasourceService;
import com.buukle.agent.insight.module.job.dto.JobCreateDTO;
import com.buukle.agent.insight.module.job.dto.JobVO;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.job.service.JobTypes;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/datasources")
public class DatasourceController {

    private static final int BAD_REQUEST = 400;

    private final DatasourceService datasourceService;
    private final JdbcDatasourceService jdbcDatasourceService;
    private final JobService jobService;
    private final AuditService auditService;

    public DatasourceController(DatasourceService datasourceService,
                                JdbcDatasourceService jdbcDatasourceService,
                                JobService jobService,
                                AuditService auditService) {
        this.datasourceService = datasourceService;
        this.jdbcDatasourceService = jdbcDatasourceService;
        this.jobService = jobService;
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResponse<List<DatasourceVO>> list(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(datasourceService.list(claims.tenantId()));
    }

    @PostMapping("/jdbc")
    public ResponseEntity<ApiResponse<JdbcImportVO>> registerJdbc(
            @Valid @RequestBody JdbcDatasourceDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            Long datasourceId = jdbcDatasourceService.register(request,
                    claims.tenantId(), claims.userId(), claims.username());
            JobVO job = jobService.create(new JobCreateDTO(
                            JobTypes.JDBC_SYNC, null, request.period(), null,
                            datasourceId, null, null, null, null),
                    claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.JDBC_REGISTER, "DATASOURCE",
                    String.valueOf(datasourceId),
                    java.util.Map.of("type", JobTypes.JDBC_SYNC));
            return ResponseEntity.ok(ApiResponse.ok(new JdbcImportVO(datasourceId, job)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/{id}/sync")
    public ResponseEntity<ApiResponse<JobVO>> sync(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            datasourceService.requireOwned(id, claims.tenantId());
            JobVO job = jobService.create(new JobCreateDTO(
                            JobTypes.JDBC_SYNC, null, null, null, id, null, null, null, null),
                    claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.JDBC_SYNC, "DATASOURCE", String.valueOf(id),
                    java.util.Map.of("jobId", job.id()));
            return ResponseEntity.ok(ApiResponse.ok(job));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

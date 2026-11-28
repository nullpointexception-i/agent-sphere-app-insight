package com.buukle.agent.insight.module.dataset.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.QualityCheckVO;
import com.buukle.agent.insight.module.dataset.service.QualityCheckService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/datasets/{datasetVersionId}/quality")
public class QualityCheckController {

    private static final int BAD_REQUEST = 400;

    private final QualityCheckService qualityCheckService;
    private final AuditService auditService;

    public QualityCheckController(QualityCheckService qualityCheckService,
                                  AuditService auditService) {
        this.qualityCheckService = qualityCheckService;
        this.auditService = auditService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<QualityCheckVO>>> latest(
            @PathVariable Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    qualityCheckService.latest(datasetVersionId, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<ApiResponse<List<QualityCheckVO>>> run(
            @PathVariable Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            List<QualityCheckVO> checks = qualityCheckService.run(
                    datasetVersionId, claims.tenantId());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.QUALITY_CHECK, "DATASET_VERSION",
                    String.valueOf(datasetVersionId),
                    java.util.Map.of("checks", checks.size()));
            return ResponseEntity.ok(ApiResponse.ok(checks));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

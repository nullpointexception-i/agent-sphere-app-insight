package com.buukle.agent.insight.module.finding.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.finding.dto.EvidenceVO;
import com.buukle.agent.insight.module.finding.dto.FindingAssignmentDTO;
import com.buukle.agent.insight.module.finding.dto.FindingStatusDTO;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/findings")
public class FindingController {

    private static final int BAD_REQUEST = 400;

    private final FindingService findingService;
    private final AuditService auditService;

    public FindingController(FindingService findingService, AuditService auditService) {
        this.findingService = findingService;
        this.auditService = auditService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<FindingVO>>> list(
            @RequestParam(required = false) Long datasetVersionId,
            @RequestParam(required = false) String ruleId,
            @RequestParam(required = false) String status,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        if (datasetVersionId == null) {
            return ResponseEntity.ok(ApiResponse.ok(List.of()));
        }
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    findingService.findings(datasetVersionId, claims.tenantId(), ruleId, status)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/scan")
    public ResponseEntity<ApiResponse<List<FindingVO>>> scan(
            @RequestParam Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            List<FindingVO> findings = findingService.scan(
                    datasetVersionId, claims.tenantId(),
                    claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.RULE_SCAN, "DATASET_VERSION",
                    String.valueOf(datasetVersionId),
                    java.util.Map.of("findings", findings.size()));
            return ResponseEntity.ok(ApiResponse.ok(findings));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<FindingVO>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody FindingStatusDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            FindingVO finding = findingService.updateStatus(
                    id, request.status(), claims.tenantId());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.FINDING_STATUS, "FINDING", String.valueOf(id),
                    java.util.Map.of("status", finding.status()));
            return ResponseEntity.ok(ApiResponse.ok(finding));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/{id}/assignment")
    public ResponseEntity<ApiResponse<FindingVO>> assign(
            @PathVariable Long id,
            @RequestBody FindingAssignmentDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            FindingVO finding = findingService.assign(id, request, claims.tenantId());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.FINDING_STATUS, "FINDING", String.valueOf(id),
                    java.util.Map.of("ownerDepartment",
                            String.valueOf(finding.ownerDepartment())));
            return ResponseEntity.ok(ApiResponse.ok(finding));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{id}/evidence")
    public ResponseEntity<ApiResponse<List<EvidenceVO>>> evidence(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    findingService.evidence(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

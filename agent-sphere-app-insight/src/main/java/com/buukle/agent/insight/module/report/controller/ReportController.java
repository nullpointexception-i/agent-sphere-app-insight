package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO;
import com.buukle.agent.insight.module.report.dto.ReportCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportReviewDTO;
import com.buukle.agent.insight.module.report.dto.ReportReviewVO;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.service.ReportService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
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
@RequestMapping("/api/v1/insight/reports")
public class ReportController {

    private static final int BAD_REQUEST = 400;

    private final ReportService reportService;
    private final AuditService auditService;

    public ReportController(ReportService reportService, AuditService auditService) {
        this.reportService = reportService;
        this.auditService = auditService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ReportVO>> create(
            @Valid @RequestBody ReportCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            ReportVO report = reportService.create(
                    request, claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.REPORT_CREATE, "REPORT", String.valueOf(report.id()),
                    java.util.Map.of("period", report.period()));
            return ResponseEntity.ok(ApiResponse.ok(report));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ReportVO>>> list(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String perspective,
            @RequestParam(required = false) String reviewStatus,
            @RequestParam(required = false) Long beforeId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    reportService.list(claims.tenantId(), period, perspective, reviewStatus, beforeId)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ReportVO>> detail(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(reportService.get(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{id}/review")
    public ResponseEntity<ApiResponse<ReportReviewVO>> reviewReadiness(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    reportService.reviewReadiness(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}/review")
    public ResponseEntity<ApiResponse<ReportVO>> review(
            @PathVariable Long id,
            @Valid @RequestBody ReportReviewDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(reportService.updateReview(
                    id, request.status(), claims.tenantId(), claims.userId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{id}/compare")
    public ResponseEntity<ApiResponse<ReportCompareVO>> compare(
            @PathVariable Long id,
            @RequestParam Long againstId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    reportService.compare(id, againstId, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping(value = "/{id}/html", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> html(
            @PathVariable Long id,
            @RequestParam(required = false) String reporter,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok()
                    .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                    .body(reportService.html(id, claims.tenantId(), reporter));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}

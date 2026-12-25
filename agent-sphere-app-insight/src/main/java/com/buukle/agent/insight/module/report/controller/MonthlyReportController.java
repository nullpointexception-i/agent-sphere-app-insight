package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRequest;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRetryRequest;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.service.MonthlyReportService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Generation and retry of deterministic monthly reports. */
@RestController
public class MonthlyReportController {

    private final MonthlyReportService monthly;

    public MonthlyReportController(MonthlyReportService monthly) {
        this.monthly = monthly;
    }

    @PostMapping("/api/v1/insight/reports/generate")
    public ResponseEntity<ApiResponse<ReportVO>> generate(
            @RequestBody MonthlyReportRequest request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.submit(request, claims)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @PostMapping("/api/v1/insight/reports/{id}/retry")
    public ResponseEntity<ApiResponse<ReportVO>> retry(@PathVariable Long id,
            @RequestBody MonthlyReportRetryRequest request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.retry(id, request, claims)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }
}

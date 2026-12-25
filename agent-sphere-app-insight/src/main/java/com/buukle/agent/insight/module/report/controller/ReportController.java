package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.report.dto.ReportDrillVO;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.service.MonthlyReportService;
import com.buukle.agent.insight.module.report.service.ReportService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** History and read access to generated reports; export is browser print in the UI. */
@RestController
@RequestMapping("/api/v1/insight/reports")
public class ReportController {

    private final ReportService reports;
    private final MonthlyReportService monthly;

    public ReportController(ReportService reports, MonthlyReportService monthly) {
        this.reports = reports;
        this.monthly = monthly;
    }

    @GetMapping
    public ApiResponse<List<ReportVO>> list(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String perspective,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(reports.list(claims.tenantId(), period, perspective));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ReportVO>> get(@PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(reports.get(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND.value(), e.getMessage()));
        }
    }

    @GetMapping("/{id}/drill")
    public ResponseEntity<ApiResponse<ReportDrillVO>> drill(@PathVariable Long id,
            @RequestParam String sheet, @RequestParam(required = false) String month,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.drill(id, claims.tenantId(), sheet, month)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }}

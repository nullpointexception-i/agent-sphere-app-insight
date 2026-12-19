package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRequest;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRetryRequest;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import com.buukle.agent.insight.module.report.dto.SalesRanking;
import com.buukle.agent.insight.module.report.service.ChapterFailure;
import com.buukle.agent.insight.module.report.service.MonthlyReportService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MonthlyReportController {
    private final MonthlyReportService monthly;

    @GetMapping("/api/v1/insight/reports/{id}/rankings/{ranking}/groups/{group}/orders")
    public ResponseEntity<ApiResponse<SalesRanking.Orders>> orders(@PathVariable Long id, @PathVariable int ranking,
            @PathVariable int group, @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            var orders = monthly.orders(id, ranking, group, claims);
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(ApiResponse.ok(orders));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(HttpStatus.FORBIDDEN.value(), e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @GetMapping("/api/v1/insight/reports/{id}/rankings/{ranking}/groups/{group}/cost-rows")
    public ResponseEntity<ApiResponse<CostRanking.Rows>> costRows(@PathVariable Long id, @PathVariable int ranking,
            @PathVariable int group, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            var rows = monthly.costRows(id, ranking, group, page, size, claims);
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                    .body(ApiResponse.ok(rows));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(HttpStatus.FORBIDDEN.value(), e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @GetMapping("/api/v1/insight/reports/{id}/rankings/{ranking}/groups/{group}/expense-rows")
    public ResponseEntity<ApiResponse<ExpenseRanking.Rows>> expenseRows(@PathVariable Long id,
            @PathVariable int ranking, @PathVariable int group, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            var rows = monthly.expenseRows(id, ranking, group, page, size, claims);
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                    .body(ApiResponse.ok(rows));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(HttpStatus.FORBIDDEN.value(), e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @GetMapping("/api/v1/insight/reports/{id}/rankings/{ranking}/groups/{group}/rows")
    public ResponseEntity<ApiResponse<?>> rankingRows(@PathVariable Long id, @PathVariable int ranking,
            @PathVariable int group, @RequestParam String kind, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            Object rows = switch (kind.trim().toLowerCase()) {
                case "cost" -> monthly.costRows(id, ranking, group, page, size, claims);
                case "expense" -> monthly.expenseRows(id, ranking, group, page, size, claims);
                default -> throw new IllegalArgumentException("unsupported ranking detail kind");
            };
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                    .body(ApiResponse.ok(rows));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(HttpStatus.FORBIDDEN.value(), e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @PostMapping("/api/v1/insight/reports/generate")
    public ResponseEntity<ApiResponse<ReportVO>> generate(@Valid @RequestBody MonthlyReportRequest request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.submit(request, claims, authorization)));
        } catch (ChapterFailure failure) {
            HttpStatus status = failure.status();
            return ResponseEntity.status(status).body(ApiResponse.error(status.value(), failure.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @PostMapping("/api/v1/insight/reports/{id}/retry")
    public ResponseEntity<ApiResponse<ReportVO>> retry(@PathVariable Long id,
            @Valid @RequestBody MonthlyReportRetryRequest request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.retry(id, request, claims, authorization)));
        } catch (ChapterFailure failure) {
            HttpStatus status = failure.status();
            return ResponseEntity.status(status).body(ApiResponse.error(status.value(), failure.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }
}

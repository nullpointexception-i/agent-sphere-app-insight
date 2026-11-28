package com.buukle.agent.insight.module.trace.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.trace.dto.CashflowVO;
import com.buukle.agent.insight.module.trace.dto.DeliveryVO;
import com.buukle.agent.insight.module.trace.dto.TraceRowVO;
import com.buukle.agent.insight.module.trace.service.TraceService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/trace")
public class TraceController {

    private static final int BAD_REQUEST = 400;

    private final TraceService traceService;

    public TraceController(TraceService traceService) {
        this.traceService = traceService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<TraceRowVO>>> search(
            @RequestParam Long datasetVersionId,
            @RequestParam(required = false) String keyword,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    traceService.search(datasetVersionId, keyword, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/deliveries")
    public ResponseEntity<ApiResponse<List<DeliveryVO>>> deliveries(
            @RequestParam Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    traceService.deliveries(datasetVersionId, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/cashflow")
    public ResponseEntity<ApiResponse<List<CashflowVO>>> cashflow(
            @RequestParam Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    traceService.cashflow(datasetVersionId, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

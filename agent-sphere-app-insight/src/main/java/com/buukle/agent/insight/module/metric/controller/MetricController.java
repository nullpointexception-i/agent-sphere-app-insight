package com.buukle.agent.insight.module.metric.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.metric.dto.MetricDefinitionVO;
import com.buukle.agent.insight.module.metric.dto.MetricBreakdownVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.dto.MetricSeriesVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/insight/metrics")
public class MetricController {

    private static final int BAD_REQUEST = 400;

    private final MetricQueryService queryService;

    public MetricController(MetricQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<java.util.List<MetricDefinitionVO>>> definitions(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    queryService.definitions(claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{code}/series")    public ResponseEntity<ApiResponse<MetricSeriesVO>> series(
            @PathVariable String code,
            @RequestParam Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    queryService.series(code, datasetVersionId, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{code}/breakdown")
    public ResponseEntity<ApiResponse<MetricBreakdownVO>> breakdown(
            @PathVariable String code,
            @RequestParam Long datasetVersionId,
            @RequestParam(required = false) String dimension,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    queryService.breakdown(code, datasetVersionId, dimension, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{code}")
    public ResponseEntity<ApiResponse<MetricResultVO>> metric(
            @PathVariable String code,
            @RequestParam Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    queryService.query(code, datasetVersionId, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

package com.buukle.agent.insight.module.metric.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.metric.dto.MetricBenchmarkCreateDTO;
import com.buukle.agent.insight.module.metric.dto.MetricBenchmarkVO;
import com.buukle.agent.insight.module.metric.service.MetricBenchmarkService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Metric benchmarks for the current tenant. */
@RestController
@RequestMapping("/api/v1/insight/metric-benchmarks")
public class MetricBenchmarkController {

    private static final int BAD_REQUEST = 400;

    private final MetricBenchmarkService service;

    public MetricBenchmarkController(MetricBenchmarkService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<MetricBenchmarkVO>>> list(
            @RequestParam(required = false) String metricCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.list(claims.tenantId(), metricCode)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<MetricBenchmarkVO>> create(
            @Valid @RequestBody MetricBenchmarkCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(service.create(
                    request, claims.tenantId(), claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

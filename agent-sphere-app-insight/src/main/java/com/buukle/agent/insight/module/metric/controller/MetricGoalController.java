package com.buukle.agent.insight.module.metric.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.metric.dto.MetricGoalCreateDTO;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.module.metric.service.MetricGoalService;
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

/** Metric goals for the current tenant. */
@RestController
@RequestMapping("/api/v1/insight/metric-goals")
public class MetricGoalController {

    private static final int BAD_REQUEST = 400;

    private final MetricGoalService service;

    public MetricGoalController(MetricGoalService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<MetricGoalVO>>> list(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String metricCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.list(claims.tenantId(), period, metricCode)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<MetricGoalVO>> create(
            @Valid @RequestBody MetricGoalCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(service.create(
                    request, claims.tenantId(), claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}/approve")
    public ResponseEntity<ApiResponse<MetricGoalVO>> approve(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    service.approve(id, claims.tenantId(), claims.userId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

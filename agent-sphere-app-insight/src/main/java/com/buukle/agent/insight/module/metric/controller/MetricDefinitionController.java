package com.buukle.agent.insight.module.metric.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.metric.dto.MetricDefinitionCreateDTO;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Tenant metric definition management. */
@RestController
@RequestMapping("/api/v1/insight/metric-definitions")
public class MetricDefinitionController {

    private static final int BAD_REQUEST = 400;

    private final MetricDefinitionService service;

    public MetricDefinitionController(MetricDefinitionService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Long>> create(
            @RequestParam String packCode,
            @Valid @RequestBody MetricDefinitionCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            MetricDefinition created = service.create(claims.tenantId(), packCode, request,
                    claims.userId(), claims.username());
            return ResponseEntity.ok(ApiResponse.ok(created.getId()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Boolean>> update(
            @PathVariable Long id,
            @RequestParam String packCode,
            @Valid @RequestBody MetricDefinitionCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            service.update(claims.tenantId(), packCode, id, request);
            return ResponseEntity.ok(ApiResponse.ok(true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}/publish")
    public ResponseEntity<ApiResponse<Boolean>> publish(
            @PathVariable Long id,
            @RequestParam String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            service.publish(claims.tenantId(), packCode, id);
            return ResponseEntity.ok(ApiResponse.ok(true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

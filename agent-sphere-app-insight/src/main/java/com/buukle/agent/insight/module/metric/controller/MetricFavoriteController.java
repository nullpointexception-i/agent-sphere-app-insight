package com.buukle.agent.insight.module.metric.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.metric.service.MetricFavoriteService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Favorite metrics for the current user. */
@RestController
@RequestMapping("/api/v1/insight/metric-favorites")
public class MetricFavoriteController {

    private static final int BAD_REQUEST = 400;

    private final MetricFavoriteService service;

    public MetricFavoriteController(MetricFavoriteService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<String>>> list(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.list(claims.tenantId(), claims.userId())));
    }

    @PostMapping("/{code}")
    public ResponseEntity<ApiResponse<List<String>>> add(
            @PathVariable String code,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    service.add(claims.tenantId(), claims.userId(), code)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @DeleteMapping("/{code}")
    public ResponseEntity<ApiResponse<List<String>>> remove(
            @PathVariable String code,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.remove(claims.tenantId(), claims.userId(), code)));
    }
}

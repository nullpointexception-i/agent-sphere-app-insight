package com.buukle.agent.insight.module.metric.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.metric.dto.PackMetricDefinitionVO;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.metric.service.MetricExecutionService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Pack-driven metric definitions and execution endpoints. */
@RestController
@RequestMapping("/api/v1/insight/pack-metrics")
public class PackMetricController {

    private static final int BAD_REQUEST = 400;

    private final MetricDefinitionService definitionService;
    private final MetricExecutionService executionService;
    private final MetricResultService resultService;

    public PackMetricController(MetricDefinitionService definitionService,
                                MetricExecutionService executionService,
                                MetricResultService resultService) {
        this.definitionService = definitionService;
        this.executionService = executionService;
        this.resultService = resultService;
    }

    @GetMapping("/definitions")
    public ResponseEntity<ApiResponse<List<PackMetricDefinitionVO>>> definitions(
            @RequestParam String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(definitionService
                    .definitions(claims.tenantId(), packCode)
                    .stream().map(PackMetricController::definition).toList()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/{code}/execute")
    public ResponseEntity<ApiResponse<PackMetricResultVO>> execute(
            @PathVariable String code,
            @RequestParam String packCode,
            @RequestParam Long datasetVersionId,
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(result(executionService.execute(
                    claims.tenantId(), packCode, code, datasetVersionId, period))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/{code}/execute-auto")
    public ResponseEntity<ApiResponse<PackMetricResultVO>> executeAuto(
            @PathVariable String code,
            @RequestParam String packCode,
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(result(executionService.executeAuto(
                    claims.tenantId(), packCode, code, period))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/results")
    public ResponseEntity<ApiResponse<List<PackMetricResultVO>>> results(
            @RequestParam String packCode,
            @RequestParam(required = false) String metricCode,
            @RequestParam(required = false) Long datasetVersionId,
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(resultService
                    .list(claims.tenantId(), packCode, metricCode, datasetVersionId, period)
                    .stream().map(PackMetricController::result).toList()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    private static PackMetricDefinitionVO definition(MetricDefinition definition) {
        return new PackMetricDefinitionVO(definition.getMetricCode(), definition.getName(),
                definition.getUnit(), definition.getAggregation(), definition.getFormula(),
                definition.getGrain(), definition.getTimeBasis(), definition.getKind(),
                definition.getVersion());
    }

    private static PackMetricResultVO result(MetricResult result) {
        return new PackMetricResultVO(result.getId(), result.getMetricCode(),
                result.getMetricVersion(), result.getDatasetVersionId(), result.getPeriod(),
                result.getAsOf(), result.getScopeType(), result.getScopeKey(), result.getValue(),
                result.getUnit(), result.getStatus(), result.getCreatedAt());
    }
}

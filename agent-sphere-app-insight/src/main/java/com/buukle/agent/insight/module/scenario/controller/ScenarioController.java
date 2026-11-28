package com.buukle.agent.insight.module.scenario.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.scenario.dto.ScenarioCreateDTO;
import com.buukle.agent.insight.module.scenario.dto.ScenarioResultVO;
import com.buukle.agent.insight.module.scenario.dto.ScenarioVO;
import com.buukle.agent.insight.module.scenario.service.ScenarioService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/insight/scenarios")
public class ScenarioController {

    private static final int BAD_REQUEST = 400;

    private final ScenarioService scenarioService;
    private final AuditService auditService;

    public ScenarioController(ScenarioService scenarioService, AuditService auditService) {
        this.scenarioService = scenarioService;
        this.auditService = auditService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ScenarioVO>>> list(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(scenarioService.list(claims.tenantId())));
    }

    @PostMapping("/preview")
    public ResponseEntity<ApiResponse<ScenarioResultVO>> preview(
            @Valid @RequestBody ScenarioCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    scenarioService.preview(request, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ScenarioVO>> save(
            @Valid @RequestBody ScenarioCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            ScenarioVO scenario = scenarioService.save(
                    request, claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.SCENARIO_SAVE, "SCENARIO", String.valueOf(scenario.id()),
                    Map.of("name", scenario.name()));
            return ResponseEntity.ok(ApiResponse.ok(scenario));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

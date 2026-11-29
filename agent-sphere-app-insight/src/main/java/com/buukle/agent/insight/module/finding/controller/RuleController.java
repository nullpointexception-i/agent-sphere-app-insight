package com.buukle.agent.insight.module.finding.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.finding.dto.RuleDefinitionVO;
import com.buukle.agent.insight.module.finding.dto.RuleRunVO;
import com.buukle.agent.insight.module.finding.service.RuleRunService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Pack rule definitions and execution. */
@RestController
@RequestMapping("/api/v1/insight/rules")
public class RuleController {

    private static final int BAD_REQUEST = 400;

    private final RuleRunService ruleRunService;

    public RuleController(RuleRunService ruleRunService) {
        this.ruleRunService = ruleRunService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<RuleDefinitionVO>>> definitions(
            @RequestParam String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    ruleRunService.definitions(claims.tenantId(), packCode)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/run")
    public ResponseEntity<ApiResponse<RuleRunVO>> run(
            @RequestParam String packCode,
            @RequestParam Long datasetVersionId,
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(ruleRunService.run(
                    claims.tenantId(), packCode, datasetVersionId, period,
                    claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

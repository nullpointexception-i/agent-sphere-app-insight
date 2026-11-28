package com.buukle.agent.insight.module.budget.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.budget.dto.BudgetCreateDTO;
import com.buukle.agent.insight.module.budget.dto.BudgetStatusDTO;
import com.buukle.agent.insight.module.budget.dto.BudgetVO;
import com.buukle.agent.insight.module.budget.service.BudgetService;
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
import java.util.Map;

@RestController
@RequestMapping("/api/v1/insight/budgets")
public class BudgetController {

    private static final int BAD_REQUEST = 400;

    private final BudgetService budgetService;
    private final AuditService auditService;

    public BudgetController(BudgetService budgetService, AuditService auditService) {
        this.budgetService = budgetService;
        this.auditService = auditService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<BudgetVO>>> list(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                budgetService.list(year, datasetVersionId, claims.tenantId())));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<BudgetVO>> create(
            @Valid @RequestBody BudgetCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            BudgetVO budget = budgetService.create(
                    request, claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.BUDGET_SAVE, "BUDGET", String.valueOf(budget.id()),
                    Map.of("metric", budget.metricCode(), "year", budget.budgetYear()));
            return ResponseEntity.ok(ApiResponse.ok(budget));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<BudgetVO>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody BudgetStatusDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            BudgetVO budget = budgetService.updateStatus(id, request.status(), claims.tenantId());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.BUDGET_STATUS, "BUDGET", String.valueOf(id),
                    Map.of("status", budget.status()));
            return ResponseEntity.ok(ApiResponse.ok(budget));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

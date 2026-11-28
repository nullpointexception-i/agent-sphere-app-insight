package com.buukle.agent.insight.module.audit.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.dto.AuditLogVO;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResponse<List<AuditLogVO>> list(
            @RequestParam(required = false) Integer limit,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(auditService.list(claims.tenantId(), limit));
    }
}

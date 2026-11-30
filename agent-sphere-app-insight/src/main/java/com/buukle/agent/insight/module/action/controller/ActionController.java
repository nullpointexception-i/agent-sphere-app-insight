package com.buukle.agent.insight.module.action.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.action.dto.ActionCreateDTO;
import com.buukle.agent.insight.module.action.dto.ActionLifecycleDTO;
import com.buukle.agent.insight.module.action.dto.ActionNotesDTO;
import com.buukle.agent.insight.module.action.dto.ActionStatusDTO;
import com.buukle.agent.insight.module.action.dto.ActionVO;
import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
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

@RestController
@RequestMapping("/api/v1/insight/actions")
public class ActionController {

    private static final int BAD_REQUEST = 400;

    private final ActionService actionService;
    private final AuditService auditService;

    public ActionController(ActionService actionService, AuditService auditService) {
        this.actionService = actionService;
        this.auditService = auditService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ActionVO>> create(
            @Valid @RequestBody ActionCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            ActionVO action = actionService.create(request, claims.tenantId(),
                    claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    "ACTION_CREATE", "ACTION", String.valueOf(action.id()),
                    java.util.Map.of("findingId", String.valueOf(action.findingId())));
            return ResponseEntity.ok(ApiResponse.ok(action));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/from-notes")
    public ResponseEntity<ApiResponse<List<ActionVO>>> createFromNotes(
            @Valid @RequestBody ActionNotesDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(actionService.createFromNotes(
                    request, claims.tenantId(), claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ActionVO>>> list(
            @RequestParam(required = false) String status,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    actionService.list(claims.tenantId(), status)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}/lifecycle")
    public ResponseEntity<ApiResponse<ActionVO>> updateLifecycle(
            @PathVariable Long id,
            @RequestBody ActionLifecycleDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(actionService.updateLifecycle(
                    id, request, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<ActionVO>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody ActionStatusDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            ActionVO action = actionService.updateStatus(id, request.status(), claims.tenantId());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    "ACTION_STATUS", "ACTION", String.valueOf(id),
                    java.util.Map.of("status", action.status()));
            return ResponseEntity.ok(ApiResponse.ok(action));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

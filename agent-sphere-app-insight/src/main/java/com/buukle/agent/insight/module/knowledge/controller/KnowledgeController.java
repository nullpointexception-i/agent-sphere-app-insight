package com.buukle.agent.insight.module.knowledge.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeCreateDTO;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeStatusDTO;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeUsageVO;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeVO;
import com.buukle.agent.insight.module.knowledge.service.KnowledgeService;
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
@RequestMapping("/api/v1/insight/knowledge")
public class KnowledgeController {

    private static final int BAD_REQUEST = 400;

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @GetMapping
    public ApiResponse<List<KnowledgeVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(knowledgeService.list(claims.tenantId(), keyword, category, status));
    }

    @GetMapping("/favorites")
    public ApiResponse<List<Long>> favorites(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(knowledgeService.favorites(
                claims.tenantId(), claims.userId()).stream().toList());
    }

    @PostMapping("/{id}/favorite")
    public ResponseEntity<ApiResponse<Boolean>> toggleFavorite(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(knowledgeService.toggleFavorite(
                    id, claims.tenantId(), claims.userId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{id}/usage")
    public ApiResponse<List<KnowledgeUsageVO>> usage(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(knowledgeService.usage(id, claims.tenantId()));
    }

    @PostMapping("/{id}/usage")
    public ResponseEntity<ApiResponse<Boolean>> recordUsage(
            @PathVariable Long id,
            @RequestParam(required = false) String scene,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            knowledgeService.recordUsage(id, claims.tenantId(), claims.userId(),
                    claims.username(), scene);
            return ResponseEntity.ok(ApiResponse.ok(true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<ApiResponse<KnowledgeVO>> create(
            @Valid @RequestBody KnowledgeCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(knowledgeService.create(
                    request, claims.tenantId(), claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/{id}/publish")
    public ResponseEntity<ApiResponse<KnowledgeVO>> publish(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(knowledgeService.publish(
                    id, claims.tenantId(), claims.userId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<KnowledgeVO>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody KnowledgeStatusDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(knowledgeService.updateStatus(
                    id, request.status(), claims.tenantId(), claims.userId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

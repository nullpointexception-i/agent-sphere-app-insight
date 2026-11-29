package com.buukle.agent.insight.module.page.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.page.dto.PageCapabilityVO;
import com.buukle.agent.insight.module.page.service.PageCapabilityService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Page readiness endpoints used by the shell and menus. */
@RestController
@RequestMapping("/api/v1/insight/pages")
public class PageCapabilityController {

    private static final int BAD_REQUEST = 400;

    private final PageCapabilityService service;

    public PageCapabilityController(PageCapabilityService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<PageCapabilityVO>>> all(
            @RequestParam String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    service.all(claims.tenantId(), packCode)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/{key}/state")
    public ResponseEntity<ApiResponse<PageCapabilityVO>> state(
            @PathVariable String key,
            @RequestParam String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    service.state(claims.tenantId(), packCode, key)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

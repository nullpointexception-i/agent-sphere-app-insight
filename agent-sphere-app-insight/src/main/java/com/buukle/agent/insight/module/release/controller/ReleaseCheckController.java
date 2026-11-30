package com.buukle.agent.insight.module.release.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.release.dto.ReleaseCheckVO;
import com.buukle.agent.insight.module.release.service.ReleaseCheckService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Pre-release reconciliation checks for dataset versions. */
@RestController
@RequestMapping("/api/v1/insight/releases")
public class ReleaseCheckController {

    private static final int BAD_REQUEST = 400;

    private final ReleaseCheckService service;

    public ReleaseCheckController(ReleaseCheckService service) {
        this.service = service;
    }

    @GetMapping("/check")
    public ResponseEntity<ApiResponse<ReleaseCheckVO>> check(
            @RequestParam Long versionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    service.check(versionId, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

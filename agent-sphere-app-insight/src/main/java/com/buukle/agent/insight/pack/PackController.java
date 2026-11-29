package com.buukle.agent.insight.pack;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.pack.dto.PackBindDTO;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import com.buukle.agent.insight.pack.dto.PackSummaryVO;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Pack manifest discovery and tenant binding. */
@RestController
@RequestMapping("/api/v1/insight/packs")
public class PackController {

    private static final int BAD_REQUEST = 400;

    private final PackRegistry packRegistry;
    private final PackBindingService packBindingService;
    private final PackActivationService packActivationService;

    public PackController(PackRegistry packRegistry, PackBindingService packBindingService,
                          PackActivationService packActivationService) {
        this.packRegistry = packRegistry;
        this.packBindingService = packBindingService;
        this.packActivationService = packActivationService;
    }

    @GetMapping
    public ApiResponse<List<PackSummaryVO>> list() {
        return ApiResponse.ok(packBindingService.summaries());
    }

    @GetMapping("/{code}")
    public ApiResponse<PackManifest> manifest(@PathVariable String code) {
        return ApiResponse.ok(packRegistry.require(code));
    }

    @GetMapping("/bindings")
    public ApiResponse<List<PackBindingVO>> bindings(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(packBindingService.list(claims.tenantId()));
    }

    @PostMapping("/{code}/bind")
    public ResponseEntity<ApiResponse<PackBindingVO>> bind(
            @PathVariable String code,
            @Valid @RequestBody PackBindDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(packActivationService.activate(
                    claims.tenantId(), code, request, claims.userId(), claims.username())));
        } catch (IllegalArgumentException | PackValidationException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

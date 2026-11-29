package com.buukle.agent.insight.module.dataset.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.dataset.dto.DataContractDTO;
import com.buukle.agent.insight.module.dataset.dto.DataContractVO;
import com.buukle.agent.insight.module.dataset.service.DataContractService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Reviewed data contracts for pack data management. */
@RestController
@RequestMapping("/api/v1/insight/data-contracts")
public class DataContractController {

    private static final int BAD_REQUEST = 400;

    private final DataContractService service;

    public DataContractController(DataContractService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<DataContractVO>>> list(
            @RequestParam String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    service.list(claims.tenantId(), packCode)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<ApiResponse<DataContractVO>> save(
            @RequestParam String packCode,
            @Valid @RequestBody DataContractDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(service.save(
                    claims.tenantId(), packCode, request, claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

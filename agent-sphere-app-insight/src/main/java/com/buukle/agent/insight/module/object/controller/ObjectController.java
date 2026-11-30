package com.buukle.agent.insight.module.object.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.object.dto.ObjectTraceVO;
import com.buukle.agent.insight.module.object.entity.InsightObjectType;
import com.buukle.agent.insight.module.object.service.ObjectTraceService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only object type and trace queries. */
@RestController
@RequestMapping("/api/v1/insight/objects")
public class ObjectController {

    private final ObjectTraceService service;

    public ObjectController(ObjectTraceService service) {
        this.service = service;
    }

    @GetMapping("/types")
    public ResponseEntity<ApiResponse<List<InsightObjectType>>> types(
            @RequestParam String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.types(claims.tenantId(), packCode)));
    }

    @GetMapping("/trace")
    public ResponseEntity<ApiResponse<ObjectTraceVO>> trace(
            @RequestParam String packCode,
            @RequestParam String type,
            @RequestParam String key,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.trace(claims.tenantId(), packCode, type, key)));
    }
}

package com.buukle.agent.insight.common.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.common.dto.HealthVO;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/insight")
public class HealthController {

    private static final String APPLICATION = "insight-api";
    private static final String VERSION = "0.1.0";

    @GetMapping("/health")
    public ApiResponse<HealthVO> health() {
        return ApiResponse.ok(new HealthVO("UP", APPLICATION, VERSION));
    }

    @GetMapping("/me")
    public ApiResponse<AsClaims> me(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ApiResponse.ok(claims);
    }
}

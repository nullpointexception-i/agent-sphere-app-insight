package com.buukle.agent.insight.module.dataset.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.dataset.dto.ModelSummaryVO;
import com.buukle.agent.insight.module.dataset.service.ModelService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/insight/model")
public class ModelController {

    private final ModelService modelService;

    public ModelController(ModelService modelService) {
        this.modelService = modelService;
    }

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<ModelSummaryVO>> summary(
            @RequestParam(required = false) Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                modelService.summary(datasetVersionId, claims.tenantId())));
    }
}

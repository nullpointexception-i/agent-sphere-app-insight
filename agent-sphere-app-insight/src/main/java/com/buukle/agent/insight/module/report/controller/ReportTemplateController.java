package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.report.dto.ReportTemplateCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateDiffVO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateVO;
import com.buukle.agent.insight.module.report.service.ReportTemplateService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/report-templates")
public class ReportTemplateController {

    private static final int BAD_REQUEST = 400;

    private final ReportTemplateService templateService;

    public ReportTemplateController(ReportTemplateService templateService) {
        this.templateService = templateService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ReportTemplateVO>>> list(
            @RequestParam(required = false) String perspective,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(templateService.list(claims.tenantId(), perspective)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ReportTemplateVO>> get(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(templateService.get(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @GetMapping("/{id}/versions")
    public ResponseEntity<ApiResponse<List<ReportTemplateVO>>> versions(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(templateService.versions(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ReportTemplateVO>> create(
            @Valid @RequestBody ReportTemplateCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(templateService.create(
                    request, claims.tenantId(), claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PostMapping("/{id}/preview-update")
    public ResponseEntity<ApiResponse<ReportTemplateDiffVO>> previewUpdate(
            @PathVariable Long id,
            @Valid @RequestBody ReportTemplateCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(templateService.previewUpdate(
                    id, request, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ReportTemplateVO>> update(
            @PathVariable Long id,
            @Valid @RequestBody ReportTemplateCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(templateService.update(
                    id, request, claims.tenantId(), claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PostMapping("/{id}/save-as")
    public ResponseEntity<ApiResponse<ReportTemplateVO>> saveAs(
            @PathVariable Long id,
            @Valid @RequestBody ReportTemplateCreateDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(templateService.saveAs(
                    id, request, claims.tenantId(), claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    @PostMapping("/{id}/publish")
    public ResponseEntity<ApiResponse<ReportTemplateVO>> publish(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    templateService.publish(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        }
    }

    private static <T> ResponseEntity<ApiResponse<T>> badRequest(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, error.getMessage()));
    }
}

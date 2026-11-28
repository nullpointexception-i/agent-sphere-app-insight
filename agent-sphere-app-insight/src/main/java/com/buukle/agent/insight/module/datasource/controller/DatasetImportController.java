package com.buukle.agent.insight.module.datasource.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.datasource.dto.ImportResultVO;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO;
import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/insight/datasets/import")
public class DatasetImportController {

    private static final int BAD_REQUEST = 400;

    private final ExcelPreviewService previewService;
    private final ExcelImportService importService;
    private final AuditService auditService;

    public DatasetImportController(ExcelPreviewService previewService,
                                   ExcelImportService importService,
                                   AuditService auditService) {
        this.previewService = previewService;
        this.importService = importService;
        this.auditService = auditService;
    }

    @PostMapping("/preview")
    public ResponseEntity<ApiResponse<WorkbookPreviewVO>> preview(
            @RequestParam("file") MultipartFile file) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(previewService.preview(file)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ImportResultVO>> importFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String sheet,
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            ImportResultVO result = importService.importWorkbook(
                    file, name, sheet, period, claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.IMPORT, "DATASET_VERSION",
                    String.valueOf(result.datasetVersionId()),
                    java.util.Map.of("rows", result.rowCount(), "version", result.version()));
            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

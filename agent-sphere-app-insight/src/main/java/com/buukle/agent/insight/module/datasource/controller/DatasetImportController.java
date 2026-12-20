package com.buukle.agent.insight.module.datasource.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.datasource.dto.ImportBatchVO;
import com.buukle.agent.insight.module.datasource.dto.ImportResultVO;
import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO;
import com.buukle.agent.insight.module.datasource.service.BatchImportService;
import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/insight/datasets/import")
public class DatasetImportController {

    private static final int BAD_REQUEST = 400;

    private final ExcelPreviewService previewService;
    private final ExcelImportService importService;
    private final BatchImportService batchImportService;
    private final AuditService auditService;
    private final ObjectMapper json;

    public DatasetImportController(ExcelPreviewService previewService,
                                   ExcelImportService importService,
                                   BatchImportService batchImportService,
                                   AuditService auditService, ObjectMapper json) {
        this.previewService = previewService;
        this.importService = importService;
        this.batchImportService = batchImportService;
        this.auditService = auditService;
        this.json = json;
    }

    @PostMapping("/preview")
    public ResponseEntity<ApiResponse<WorkbookPreviewVO>> preview(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String salesMapping,
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            var mapping = review(salesMapping, SalesMapping.class);
            return ResponseEntity.ok(ApiResponse.ok(
                    previewService.preview(file, mapping, claims.tenantId(), period)));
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
            @RequestParam(required = false) String packCode,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            ImportResultVO result = importService.importWorkbook(
                    file, name, sheet, period, claims.tenantId(), claims.userId(),
                    claims.username(), packCode);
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

    @PostMapping("/batch")
    public ResponseEntity<ApiResponse<ImportBatchVO>> importBatch(
            @RequestParam("files") MultipartFile[] files,
            @RequestParam(required = false) String period,
            @RequestParam(defaultValue = "true") boolean importAllSheets,
            @RequestParam(required = false) String packCode,
            @RequestParam(defaultValue = "false") boolean autoBindPack,
            @RequestParam(required = false) String salesMappings,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            ImportBatchVO batch = batchImportService.create(files, period, importAllSheets,
                    packCode, autoBindPack, claims.tenantId(), claims.userId(), claims.username(),
                    review(salesMappings, SalesMapping[].class));
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.IMPORT, "IMPORT_BATCH", String.valueOf(batch.id()),
                    Map.of("files", batch.totalFiles(),
                            "importAllSheets", batch.importAllSheets()));
            return ResponseEntity.ok(ApiResponse.ok(batch));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    private <T> T review(String value, Class<T> type) {
        if (value == null) return null;
        try {
            T parsed = json.readValue(value, type);
            if (parsed == null) throw new IllegalArgumentException("missing workbook mapping");
            return parsed;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("invalid workbook mapping", e);
        }
    }

    @GetMapping("/batches/{id}")
    public ResponseEntity<ApiResponse<ImportBatchVO>> batch(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    batchImportService.get(id, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/batches")
    public ResponseEntity<ApiResponse<List<ImportBatchVO>>> batches(
            @RequestParam(defaultValue = "20") int limit,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    batchImportService.list(claims.tenantId(), limit)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

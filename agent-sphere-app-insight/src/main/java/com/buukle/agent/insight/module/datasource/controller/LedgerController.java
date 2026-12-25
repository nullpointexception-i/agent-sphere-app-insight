package com.buukle.agent.insight.module.datasource.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO.Review;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.metric.dto.LedgerOverviewVO;
import com.buukle.agent.insight.module.metric.dto.LedgerDrillVO;
import com.buukle.agent.insight.module.metric.dto.LedgerSeriesVO;
import com.buukle.agent.insight.module.metric.dto.LedgerLibraryItem;
import com.buukle.agent.insight.module.metric.dto.LedgerTopicVO;
import com.buukle.agent.insight.module.metric.service.LedgerDrillService;
import com.buukle.agent.insight.module.metric.service.LedgerOverviewService;
import com.buukle.agent.insight.module.metric.service.LedgerLibraryService;
import com.buukle.agent.insight.module.metric.service.LedgerTopicService;
import com.buukle.agent.insight.module.datasource.dto.LedgerImportResultVO;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.security.dto.AsClaims;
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

/** Import and monthly release endpoints for the operations ledger workbook. */
@RestController
@RequestMapping("/api/v1/insight/ledger")
public class LedgerController {

    private static final int BAD_REQUEST = 400;

    private final LedgerWorkbookImportService importService;
    private final LedgerReleaseService releaseService;
    private final LedgerOverviewService overviewService;
    private final LedgerDrillService drillService;
    private final LedgerTopicService topicService;
    private final LedgerLibraryService libraryService;
    private final AuditService auditService;

    public LedgerController(LedgerWorkbookImportService importService,
                            LedgerReleaseService releaseService, LedgerOverviewService overviewService,
                            LedgerDrillService drillService, LedgerTopicService topicService,
                            LedgerLibraryService libraryService, AuditService auditService) {
        this.importService = importService;
        this.releaseService = releaseService;
        this.overviewService = overviewService;
        this.drillService = drillService;
        this.topicService = topicService;
        this.libraryService = libraryService;
        this.auditService = auditService;
    }

    @PostMapping("/import")
    public ResponseEntity<ApiResponse<LedgerImportResultVO>> importWorkbook(
            @RequestParam("file") MultipartFile file,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            LedgerImportResultVO result = importService.importWorkbook(
                    file, claims.tenantId(), claims.userId(), claims.username());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.IMPORT, "LEDGER_WORKBOOK", result.fileName(),
                    Map.of("tables", result.tablesImported(), "versions", result.versionsCreated(),
                            "rows", result.rowsImported()));
            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/overview")
    public ResponseEntity<ApiResponse<LedgerOverviewVO>> overview(
            @RequestParam String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(overviewService.overview(claims.tenantId(), period)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/series")
    public ResponseEntity<ApiResponse<LedgerSeriesVO>> series(
            @RequestParam String code,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(overviewService.series(claims.tenantId(), code)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/library")
    public ResponseEntity<ApiResponse<List<LedgerLibraryItem>>> library(
            @RequestParam String period,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String favorite,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(libraryService.library(claims.tenantId(),
                    claims.userId(), period, query, department, category, favorite)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/topics")
    public ResponseEntity<ApiResponse<List<LedgerTopicVO>>> topics(
            @RequestParam String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(topicService.topics(claims.tenantId(), period)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/drill/{key}")
    public ResponseEntity<ApiResponse<LedgerDrillVO>> drill(
            @PathVariable String key,
            @RequestParam String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    drillService.drill(claims.tenantId(), key, period)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/releases/review")
    public ResponseEntity<ApiResponse<Review>> review(
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(releaseService.review(claims.tenantId(), period)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/releases")
    public ResponseEntity<ApiResponse<LedgerReleaseVO>> publish(
            @RequestParam String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    releaseService.publish(claims.tenantId(), period, claims.userId(), claims.username())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/releases/{id}")
    public ResponseEntity<ApiResponse<LedgerReleaseVO>> get(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(releaseService.get(claims.tenantId(), id)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }
}

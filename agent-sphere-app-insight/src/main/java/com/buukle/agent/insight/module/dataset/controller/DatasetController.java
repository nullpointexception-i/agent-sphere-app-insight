package com.buukle.agent.insight.module.dataset.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodsVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseDTO;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO;
import com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService;
import com.buukle.agent.insight.module.dataset.dto.PublishVersionItemVO;
import com.buukle.agent.insight.module.dataset.dto.PublishVersionsDTO;
import com.buukle.agent.insight.module.dataset.dto.PublishVersionsResultVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/insight/datasets")
public class DatasetController {

    private static final int BAD_REQUEST = 400;
    private static final int MAX_PUBLISH_BATCH = 200;

    private final DatasetService datasetService;
    private final AuditService auditService;

    private final MonthlyReleaseService monthly;

    public DatasetController(DatasetService datasetService, AuditService auditService, MonthlyReleaseService monthly) {
        this.datasetService = datasetService;
        this.auditService = auditService;
        this.monthly = monthly;
    }

    @GetMapping("/monthly-releases")
    public ResponseEntity<ApiResponse<MonthlyReleaseVO.Review>> review(
            @RequestParam(required = false) String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.review(claims.tenantId(), period)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping("/monthly-releases/{id}")
    public ResponseEntity<ApiResponse<MonthlyReleaseVO>> release(
            @PathVariable Long id, @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.get(claims.tenantId(), id)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/monthly-releases")
    public ResponseEntity<ApiResponse<MonthlyReleaseVO>> confirm(
            @RequestBody MonthlyReleaseDTO request, @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(monthly.confirm(claims.tenantId(), claims.userId(),
                    claims.username(), request)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<DatasetVO>>> datasets(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(datasetService.datasets(claims.tenantId())));
    }

    @GetMapping("/periods")
    public ResponseEntity<ApiResponse<DatasetPeriodsVO>> periods(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(datasetService.periods(claims.tenantId())));
    }

    @GetMapping("/default")
    public ResponseEntity<ApiResponse<DatasetVersionVO>> defaultVersion(
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        DatasetVersion version = datasetService.defaultVersion(claims.tenantId());
        return ResponseEntity.ok(ApiResponse.ok(version == null ? null
                : datasetService.version(version.getId(), claims.tenantId())));
    }

    @GetMapping("/versions")
    public ResponseEntity<ApiResponse<List<DatasetVersionVO>>> versions(
            @RequestParam(required = false) Long datasetId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        return ResponseEntity.ok(ApiResponse.ok(
                datasetService.versions(claims.tenantId(), datasetId)));
    }

    @PostMapping("/versions/backfill-period")
    public ResponseEntity<ApiResponse<Integer>> backfillPeriod(
            @RequestParam String period,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    datasetService.backfillPeriod(claims.tenantId(), period)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/versions/{id}/publish")
    public ResponseEntity<ApiResponse<DatasetVersionVO>> publish(
            @PathVariable Long id,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            DatasetVersionVO version = datasetService.publish(id, claims.tenantId());
            auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                    AuditActions.DATASET_PUBLISH, "DATASET_VERSION", String.valueOf(id),
                    Map.of("version", version.version()));
            return ResponseEntity.ok(ApiResponse.ok(version));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST, e.getMessage()));
        }
    }

    @PostMapping("/versions/publish")
    public ResponseEntity<ApiResponse<PublishVersionsResultVO>> publishBatch(
            @RequestBody(required = false) PublishVersionsDTO dto,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        if (dto == null || dto.ids() == null || dto.ids().isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(BAD_REQUEST, "ids are required"));
        }
        Set<Long> ids = new LinkedHashSet<>(dto.ids());
        if (ids.size() > MAX_PUBLISH_BATCH) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST,
                    "at most " + MAX_PUBLISH_BATCH + " versions per request"));
        }
        if (datasetService.containsBusinessTable(ids, claims.tenantId())) {
            return ResponseEntity.badRequest().body(ApiResponse.error(BAD_REQUEST,
                    "review and confirm one monthly selection instead of a partial batch"));
        }
        int published = 0;
        int skipped = 0;
        int failed = 0;
        List<PublishVersionItemVO> items = new ArrayList<>();
        for (Long id : ids) {
            try {
                DatasetVersionVO existing = datasetService.version(id, claims.tenantId());
                if (DatasetService.STATUS_PUBLISHED.equalsIgnoreCase(existing.status())) {
                    skipped++;
                    items.add(new PublishVersionItemVO(id, "SKIPPED", "already published"));
                    continue;
                }
                DatasetVersionVO version = datasetService.publish(id, claims.tenantId());
                auditService.record(claims.tenantId(), claims.userId(), claims.username(),
                        AuditActions.DATASET_PUBLISH, "DATASET_VERSION", String.valueOf(id),
                        Map.of("version", version.version()));
                published++;
                items.add(new PublishVersionItemVO(id, "PUBLISHED", null));
            } catch (IllegalArgumentException e) {
                failed++;
                items.add(new PublishVersionItemVO(id, "FAILED", e.getMessage()));
            }
        }
        return ResponseEntity.ok(ApiResponse.ok(
                new PublishVersionsResultVO(published, skipped, failed, items)));
    }
}

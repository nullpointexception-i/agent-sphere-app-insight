package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.report.dto.ReportOutlineDTO;
import com.buukle.agent.insight.module.report.dto.ReportOutlineVO;
import com.buukle.agent.insight.module.report.dto.ReportPerspectiveVO;
import com.buukle.agent.insight.module.report.service.ReportOutlineService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insight/reports")
public class ReportOutlineController {

    private final ReportOutlineService outlines;

    public ReportOutlineController(ReportOutlineService outlines) {
        this.outlines = outlines;
    }

    @GetMapping("/perspectives")
    public ApiResponse<List<ReportPerspectiveVO>> perspectives() {
        return ApiResponse.ok(outlines.perspectives());
    }

    @GetMapping("/rankings/options")
    public ResponseEntity<ApiResponse<List<String>>> rankingOptions(
            @RequestParam(defaultValue = "sales") String kind, @RequestParam String period,
            @RequestParam Long datasetVersionId, @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(outlines.rankingOptions(kind, period, datasetVersionId,
                    claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @GetMapping("/rankings/{kind}/options")
    public ResponseEntity<ApiResponse<List<String>>> rankingOptionsPath(@PathVariable String kind,
            @RequestParam String period, @RequestParam Long datasetVersionId,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(outlines.rankingOptions(kind, period, datasetVersionId,
                    claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }

    @PostMapping("/outline/confirm")
    public ResponseEntity<ApiResponse<ReportOutlineVO>> confirm(@RequestBody ReportOutlineDTO request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims) {
        try {
            return ResponseEntity.ok(ApiResponse.ok(outlines.confirm(request, claims.tenantId())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), e.getMessage()));
        }
    }
}

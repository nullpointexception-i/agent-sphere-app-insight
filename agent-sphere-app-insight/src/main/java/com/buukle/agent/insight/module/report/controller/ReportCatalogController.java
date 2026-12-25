package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.report.dto.ReportCatalogVO;
import com.buukle.agent.insight.module.report.service.ReportCatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes the pack-driven report catalog to the config card. */
@RestController
@RequestMapping("/api/v1/insight/reports")
public class ReportCatalogController {

    private final ReportCatalogService catalog;

    public ReportCatalogController(ReportCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/catalog")
    public ApiResponse<ReportCatalogVO> catalog() {
        return ApiResponse.ok(catalog.catalog());
    }
}

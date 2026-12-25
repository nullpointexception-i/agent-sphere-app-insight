package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.report.dto.ReportCatalogVO;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.springframework.stereotype.Service;

import java.util.List;

/** Reads the report perspective/chapter catalog from the ledger pack manifest. */
@Service
public class ReportCatalogService {

    private final PackRegistry packRegistry;

    public ReportCatalogService(PackRegistry packRegistry) {
        this.packRegistry = packRegistry;
    }

    /** Catalog of all perspectives; enabled flags mark the implemented phase. */
    public ReportCatalogVO catalog() {
        PackManifest manifest = packRegistry.require(LedgerWorkbookImportService.LEDGER_PACK);
        List<ReportCatalogVO.Perspective> perspectives = manifest.reportTemplates().stream()
                .map(template -> new ReportCatalogVO.Perspective(
                        template.code(), template.name(), template.scope(), template.isEnabled(),
                        template.chapters().stream()
                                .map(chapter -> new ReportCatalogVO.Chapter(
                                        chapter.code(), chapter.title(),
                                        chapter.shortTitle() == null ? chapter.title() : chapter.shortTitle(),
                                        chapter.description(), chapter.componentKey(),
                                        chapter.metricCodes(), chapter.params()))
                                .toList()))
                .toList();
        return new ReportCatalogVO(perspectives);
    }

    /** One perspective template or null when the code is unknown. */
    public PackManifest.ReportTemplate template(String perspective) {
        PackManifest manifest = packRegistry.require(LedgerWorkbookImportService.LEDGER_PACK);
        return manifest.reportTemplates().stream()
                .filter(template -> template.code().equals(perspective))
                .findFirst().orElse(null);
    }
}

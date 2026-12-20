package com.buukle.agent.insight.module.report.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportPerspectiveCatalogTest {

    @Test
    void mapsEveryConfirmedPerspectiveChapterToItsRegisteredMetrics() {
        assertEquals(List.of("SALES_REVENUE", "OPERATING_PROFIT", "GROSS_MARGIN", "EXPENSE_RATE"),
                ReportPerspectiveCatalog.metrics("ENTERPRISE", "OPERATIONS_OVERVIEW", List.of("OPERATIONS_OVERVIEW")));
        assertEquals(List.of("SALES_REVENUE", "SALES_REVENUE_ATTAINMENT"),
                ReportPerspectiveCatalog.metrics("SALES", "REVENUE_AND_BUDGET", List.of("REVENUE_AND_BUDGET")));
        assertEquals(List.of("DIRECT_COST"),
                ReportPerspectiveCatalog.metrics("MANUFACTURING", "COST_COMPONENTS", List.of("COST_COMPONENTS")));
        assertEquals(List.of("INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY"),
                ReportPerspectiveCatalog.metrics("MANUFACTURING", "INVENTORY_AND_PICKING",
                        List.of("INVENTORY_AND_PICKING")));
    }

    @Test
    void recommendationChapterOnlyUsesFactsFromSelectedChapters() {
        assertEquals(List.of("SALES_REVENUE", "OPERATING_PROFIT", "GROSS_MARGIN", "EXPENSE_RATE"),
                ReportPerspectiveCatalog.metrics("ENTERPRISE", "KEY_CHANGES",
                        List.of("OPERATIONS_OVERVIEW", "KEY_CHANGES")));
        assertTrue(ReportPerspectiveCatalog.metrics("ENTERPRISE", "KEY_CHANGES", List.of("KEY_CHANGES")).isEmpty());
    }
}

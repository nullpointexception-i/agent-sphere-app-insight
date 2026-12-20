package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static com.buukle.agent.insight.module.datasource.SalesWorkbookTest.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class CostWorkbookTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ExcelPreviewService preview = new ExcelPreviewService(mock(ImportFileMapper.class), json);

    @Test
    void reviewsOnlyTheThreeCostComponentsWithTheirUnitsAndOriginalRows() throws Exception {
        var file = costs("2026-11", 7);
        var review = json.valueToTree(preview.preview(file, null, 1L, "2026-12"));
        var mapping = review.at("/sales/mapping");
        assertThat(mapping.path("tableType").asText()).isEqualTo("cost");
        assertThat(mapping.path("sheet").asText()).isEqualTo("Ledger");
        assertThat(mapping.path("headerRow").asInt()).isEqualTo(3);
        assertThat(mapping.at("/columns/product_code").asInt()).isEqualTo(2);
        assertThat(mapping.at("/units/labor_cost").asText()).isEqualTo("FEN");
        assertThat(mapping.at("/units/material_cost").asText()).isEqualTo("WAN_CNY");
        var confirmed = json.valueToTree(preview.preview(file, json.treeToValue(mapping, SalesMapping.class), 1L, "2026-12"));
        assertThat(confirmed.at("/sales/issues")).isEmpty();
        var summary = confirmed.path("costSummary");
        assertThat(summary.path("period").asText()).isEqualTo("2026-11");
        assertThat(summary.path("rowCount").asInt()).isEqualTo(7);
        assertThat(summary.path("sourceRows").toString()).isEqualTo("[4,5,6,7,8,9,10]");
        assertThat(summary.path("materialCost").decimalValue()).isEqualByComparingTo("700");
        assertThat(summary.path("laborCost").decimalValue()).isEqualByComparingTo("140");
        assertThat(summary.path("manufacturingOverhead").decimalValue()).isEqualByComparingTo("35");
    }

    @Test
    void internalCostTitleOverridesTheImportMonthAndInvalidDetailCannotBecomeAPartialReplacement() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Unit costs");
            row(sheet, 1, "2026年10月生产制造成本表");
            row(sheet, 2, "产品编码", "材料成本", "人工成本", "制造费用");
            row(sheet, 3, "P1", 12, 0, 3);
            var valid = preview.preview(SalesWorkbookTest.file(book), null, null, "2026-11");
            assertThat(valid.costSummary().period()).isEqualTo("2026-10");
            assertThat(valid.costSummary().laborCost()).isZero();
            row(sheet, 4, "P2", 15, "", 2);
            var invalid = preview.preview(SalesWorkbookTest.file(book), valid.sales().mapping(), null, "2026-11");
            assertThat(invalid.costSummary()).isNull();
            assertThat(invalid.sales().issues()).extracting("row").containsExactly(4);
            assertThat(invalid.sales().issues()).extracting("field").containsExactly("labor_cost");
        }
    }

    static MockMultipartFile novemberCosts() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Factory");
            row(sheet, 1, "2026年11月生产制造成本表");
            row(sheet, 2, "产品编码", "数量", "单价", "材料成本（元）", "人工成本（元）", "制造费用（元）", "成本合计");
            for (int i = 0; i < 6; i++) row(sheet, i + 3, "Part-" + i, 10, 650, 4500, 500, 1500, 6500);
            row(sheet, 9, "Part-6", 8, 1069, 6296, 810, 1446, 8552);
            row(sheet, 10, "小计", 68, "", 33296, 3810, 10446, 47552);
            row(sheet, 11, "合计", 68, "", 33296, 3810, 10446, 47552);
            return new MockMultipartFile("file", "factory.xlsx", "application/octet-stream",
                    SalesWorkbookTest.file(book).getBytes());
        }
    }

    static MockMultipartFile costs(String period, int lines) throws Exception {
        try (var book = new XSSFWorkbook()) {
            row(book.createSheet("Notes"), 1, "Read first");
            var sheet = book.createSheet("Ledger");
            if (period != null) row(sheet, 1, "核算期间 " + period);
            row(sheet, 3, "制造费用（元）", "产品编码", "人工成本（分）", "材料成本（万元）", "总成本");
            for (int i = 0; i < lines; i++) row(sheet, i + 4, 5, "P" + i, 2000, 0.01, 125);
            row(sheet, lines + 4, "合计", "", 2000 * lines, 0.01 * lines, 125 * lines);
            row(sheet, lines + 5, "说明：月度费用");
            return new MockMultipartFile("file", "ledger.xlsx", "application/octet-stream",
                    SalesWorkbookTest.file(book).getBytes());
        }
    }
}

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

class FulfillmentWorkbookTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ExcelPreviewService preview = new ExcelPreviewService(mock(ImportFileMapper.class), json);

    @Test
    void weeklyCountsRequireAMonthAndIgnoreWeeklyPercentagesAndTheGrandTotal() throws Exception {
        var file = picking();
        var proposal = preview.preview(file, null, null);
        var mapping = proposal.sales().mapping();
        assertThat(mapping.tableType()).isEqualTo("picking");
        assertThat(mapping.columns()).containsExactlyInAnyOrderEntriesOf(
                java.util.Map.of("picking_lines", 2, "picking_error_lines", 3));
        assertThat(proposal.sales().issues()).extracting("code").containsExactly("MISSING_PERIOD");
        var review = preview.preview(file, mapping, null, "2026-11");
        assertThat(review.sales().issues()).isEmpty();
        assertThat(review.sales().businessDate().source()).isEqualTo("IMPORT_PERIOD");
        var summary = json.valueToTree(review).at("/fulfillmentSummaries/0");
        assertThat(summary.path("period").asText()).isEqualTo("2026-11");
        assertThat(summary.path("sourceRows").toString()).isEqualTo("[3,4,5,6]");
        assertThat(summary.at("/totals/picking_lines").intValue()).isEqualTo(790);
        assertThat(summary.at("/totals/picking_error_lines").intValue()).isEqualTo(7);
    }

    @Test
    void stockBalancesUseTheInternalMonthAndCurrenciesNotAPrecomputedAverage() throws Exception {
        var file = inventory("2026年11月存货库存表");
        var review = preview.preview(file, null, null, "2026-12");
        var mapping = review.sales().mapping();
        assertThat(mapping.tableType()).isEqualTo("inventory");
        assertThat(mapping.units()).containsEntry("opening_inventory", "WAN_CNY")
                .containsEntry("closing_inventory", "FEN");
        assertThat(review.sales().issues()).isEmpty();
        var summary = json.valueToTree(preview.preview(file, mapping, null, "2026-12")).at("/fulfillmentSummaries/0");
        assertThat(summary.path("period").asText()).isEqualTo("2026-11");
        assertThat(summary.path("sourceRows").toString()).isEqualTo("[3]");
        assertThat(summary.at("/totals/opening_inventory").decimalValue()).isEqualByComparingTo("36000");
        assertThat(summary.at("/totals/closing_inventory").decimalValue()).isEqualByComparingTo("42000");
    }

    @Test
    void aBadWeeklyCountBlocksEveryMonthAndPointsToTheOriginalRows() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Review");
            row(sheet, 1, "拣货日期", "拣货总行数", "错拣行数");
            row(sheet, 2, "2026-12-03", 100, 0);
            row(sheet, 3, "2026-11-10", 3, 4);
            row(sheet, 4, "2026-11-17", 10, -1);
            row(sheet, 5, "2026-11-24", 3.5, 0);
            var invalid = preview.preview(SalesWorkbookTest.file(book), null, null, "2026-12");
            assertThat(invalid.sales().issues()).extracting("row").containsExactlyInAnyOrder(3, 4, 5);
            assertThat(invalid.fulfillmentSummaries()).isEmpty();
            row(sheet, 3, "2026-11-10", 4, 4);
            row(sheet, 4, "2026-11-17", 10, 1);
            row(sheet, 5, "2026-11-24", 3, 0);
            var valid = preview.preview(SalesWorkbookTest.file(book), invalid.sales().mapping(), null, "2026-12");
            assertThat(valid.sales().issues()).isEmpty();
            assertThat(valid.fulfillmentSummaries()).extracting("period").containsExactly("2026-11", "2026-12");
            assertThat(valid.fulfillmentSummaries().getFirst().totals().get("picking_lines")).isEqualByComparingTo("17");
        }
    }

    @Test
    void compactPickingHeadersStillNeedCountsAndARealBusinessMonth() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Warehouse");
            row(sheet, 1, "仓储拣货表");
            row(sheet, 2, "周次", "总行", "错误行", "拣货准确率");
            row(sheet, 3, "2026-W11", 200, 2, "99%");
            var file = SalesWorkbookTest.file(book);
            var proposal = preview.preview(file, null, null, "2026-12");
            assertThat(proposal.sales().issues()).isEmpty();
            assertThat(proposal.fulfillmentSummaries().getFirst().period()).isEqualTo("2026-12");
            var mapping = proposal.sales().mapping();
            var wrong = new SalesMapping(mapping.sheet(), 2,
                    java.util.Map.of("picking_lines", 2, "picking_error_lines", 4), mapping.units(), mapping.layout(), "picking");
            var invalid = preview.preview(file, wrong, null, "2026-12");
            assertThat(invalid.sales().issues()).extracting("code").containsExactly("INVALID_COLUMN");
            assertThat(invalid.fulfillmentSummaries()).isEmpty();
        }
    }

    static MockMultipartFile inventory(String title) throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Stock");
            row(sheet, 1, title);
            row(sheet, 2, "类别", "期末存货（分）", "期初存货（万元）", "平均存货（元）");
            row(sheet, 3, "商品", 4200000, 3.6, 1);
            row(sheet, 4, "合计", 4200000, 3.6, 1);
            return SalesWorkbookTest.file(book);
        }
    }

    static MockMultipartFile picking() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Dispatch");
            row(sheet, 1, "仓储拣货表");
            row(sheet, 2, "周次", "总拣货行数", "错误行数", "周准确率");
            row(sheet, 3, "第1周", 10, 3, "70%");
            row(sheet, 4, "第2周", 200, 2, "99%");
            row(sheet, 5, "第3周", 500, 2, "99.6%");
            row(sheet, 6, "第4周", 80, 0, "100%");
            row(sheet, 7, "总计", 790, 7, "99.11%");
            return SalesWorkbookTest.file(book);
        }
    }
}

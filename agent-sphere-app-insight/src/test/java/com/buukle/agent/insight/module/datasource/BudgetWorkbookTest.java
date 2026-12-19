package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static com.buukle.agent.insight.module.datasource.SalesWorkbookTest.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class BudgetWorkbookTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ExcelPreviewService preview = new ExcelPreviewService(mock(ImportFileMapper.class), json);

    @Test
    void previewsBudgetTargetsByMetricAndPreservesSourceRows() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Budget");
            row(sheet, 1, "预算目标");
            row(sheet, 2, "目标项", "目标金额（元）", "统计年月");
            row(sheet, 3, "销售收入", 65000, "2026-11");
            row(sheet, 4, "经营利润", 4000, "2026-11");
            row(sheet, 5, "合计", 69000, "2026-11");

            var review = preview.preview(SalesWorkbookTest.file(book), null, null, null);

            assertThat(review.sales().mapping().tableType()).isEqualTo("budget");
            assertThat(review.sales().issues()).isEmpty();
            assertThat(review.sales().mapping().columns())
                    .containsAllEntriesOf(Map.of("budget_metric", 1, "budget_target", 2, "business_date", 3));
            assertThat(review.financeSummaries()).singleElement().satisfies(summary -> {
                assertThat(summary.period()).isEqualTo("2026-11");
                assertThat(summary.rowCount()).isEqualTo(2);
                assertThat(summary.amount()).isEqualByComparingTo("69000");
                assertThat(summary.sourceRows()).containsExactly(3, 4);
            });
        }
    }

    @Test
    void acceptsTheApprovedSampleBudgetTargetLabels() throws Exception {
        // The approved sample workbook is the canonical budget input (spec 3.1,
        // ticket 12): its target labels must import as-is, without relabeling.
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("预算目标表");
            row(sheet, 1, "预算目标表（财务域｜用于计算达成率）");
            row(sheet, 2, "目标项", "目标值（元）", "说明");
            row(sheet, 3, "预算收入目标（营业收入）", 65000, "对应营业收入指标");
            row(sheet, 4, "预算利润目标（经营利润）", 4000, "对应经营利润指标");

            var review = preview.preview(SalesWorkbookTest.file(book), null, null, "2026-11");

            assertThat(review.sales().mapping().tableType()).isEqualTo("budget");
            assertThat(review.sales().issues()).isEmpty();
            assertThat(review.financeSummaries()).singleElement().satisfies(summary -> {
                assertThat(summary.period()).isEqualTo("2026-11");
                assertThat(summary.rowCount()).isEqualTo(2);
                assertThat(summary.amount()).isEqualByComparingTo("69000");
                assertThat(summary.sourceRows()).containsExactly(3, 4);
            });
        }
    }

    @Test
    void requiresAReviewedMetricForEachBudgetRowAndRejectsUnknownTargets() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Budget");
            row(sheet, 1, "目标项", "目标金额（元）");
            row(sheet, 2, "其他目标", 100);

            var review = preview.preview(SalesWorkbookTest.file(book), null, null, "2026-11");

            assertThat(review.sales().mapping().tableType()).isEqualTo("budget");
            assertThat(review.sales().issues()).extracting("code").contains("INVALID_BUDGET_METRIC");
            assertThat(review.financeSummaries()).isEmpty();
        }
    }

    static MockMultipartFile targets(Integer revenueTarget, Integer profitTarget) throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Budget");
            row(sheet, 1, "目标项", "目标金额（元）");
            int rowNumber = 2;
            if (revenueTarget != null) row(sheet, rowNumber++, "销售收入", revenueTarget);
            if (profitTarget != null) row(sheet, rowNumber, "经营利润", profitTarget);
            return new MockMultipartFile("file", "budget.xlsx", "application/octet-stream",
                    SalesWorkbookTest.file(book).getBytes());
        }
    }
}

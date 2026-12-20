package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.datasource.service.BusinessDateResolver;
import com.buukle.agent.insight.module.datasource.service.BusinessDateResolver.Resolution;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BusinessDateResolverTest {

    @Test
    void usesTheConfirmedOrderDateColumnInsteadOfARefundDateColumn() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Sales");
            row(sheet, 1, "订单号", "订单日期", "退款日期", "金额");
            row(sheet, 2, "O-1", "2026-11-30", "2026-12-02", "10");

            Resolution result = BusinessDateResolver.resolve(
                    sheet, 1, List.of("订单号", "订单日期", "退款日期", "金额"),
                    2, true, "2026-12");

            assertThat(result.source()).isEqualTo(BusinessDateResolver.ROW_DATE);
            assertThat(result.period()).isEqualTo("2026-11");
            assertThat(result.issues()).isEmpty();
            assertThat(result.periods()).singleElement().satisfies(period -> {
                assertThat(period.period()).isEqualTo("2026-11");
                assertThat(period.sourceRows()).containsExactly(2);
            });
        }
    }

    @Test
    void prefersAnInternalStatisticalPeriodOverTheImportPageMonth() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Costs");
            row(sheet, 1, "统计年月：2026年10月");
            row(sheet, 2, "科目", "金额");
            row(sheet, 3, "材料", "12");

            Resolution result = BusinessDateResolver.resolve(
                    sheet, 2, List.of("科目", "金额"), null, false, "2026-11");

            assertThat(result.source()).isEqualTo(BusinessDateResolver.INTERNAL_PERIOD);
            assertThat(result.period()).isEqualTo("2026-10");
            assertThat(result.issues()).isEmpty();
        }
    }

    @Test
    void fallsBackToTheImportPageMonthOnlyWhenTheWorkbookHasNoDateEvidence() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Costs");
            row(sheet, 1, "科目", "金额");
            row(sheet, 2, "材料", "12");

            Resolution result = BusinessDateResolver.resolve(
                    sheet, 1, List.of("科目", "金额"), null, false, "2026-11");

            assertThat(result.source()).isEqualTo(BusinessDateResolver.IMPORT_PERIOD);
            assertThat(result.period()).isEqualTo("2026-11");
            assertThat(result.issues()).isEmpty();
        }
    }

    @Test
    void reportsEveryUnusableDateWithTheOriginalWorksheetRowAndBlocksTheFile() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Sales");
            row(sheet, 1, "订单号", "业务日期");
            row(sheet, 2, "O-1", "2026-11-01");
            row(sheet, 3, "O-2", "");
            row(sheet, 4, "O-3", "not-a-date");

            Resolution result = BusinessDateResolver.resolve(
                    sheet, 1, List.of("订单号", "业务日期"), 2, true, null);

            assertThat(result.source()).isEqualTo(BusinessDateResolver.ROW_DATE);
            assertThat(result.issues()).extracting("row").containsExactly(3, 4);
            assertThat(result.issues()).extracting("code")
                    .containsExactly("INVALID_DATE", "INVALID_DATE");
            assertThat(result.period()).isEqualTo("2026-11");
        }
    }

    @Test
    void keepsAllPeriodsVisibleForTheFutureMonthlySplitFlow() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Sales");
            row(sheet, 1, "订单号", "业务日期");
            row(sheet, 2, "O-1", "2026-10-31");
            row(sheet, 3, "O-2", "2026-11-01");

            Resolution result = BusinessDateResolver.resolve(
                    sheet, 1, List.of("订单号", "业务日期"), 2, true, null);

            assertThat(result.periods()).extracting("period")
                    .containsExactly("2026-10", "2026-11");
            assertThat(result.issues()).extracting("code").contains(BusinessDateResolver.MULTIPLE_MONTHS);
        }
    }

    private static void row(Sheet sheet, int number, String... values) {
        var row = sheet.createRow(number - 1);
        for (int index = 0; index < values.length; index++) {
            row.createCell(index).setCellValue(values[index]);
        }
    }
}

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

class ExpenseWorkbookTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ExcelPreviewService preview = new ExcelPreviewService(mock(ImportFileMapper.class), json);

    @Test
    void reviewsUndatedExpensesInYuanWithoutRecountingVariableSubtotalsOrTotals() throws Exception {
        var file = expenses(1800, 2671);
        var suggested = preview.preview(file, null, null, null).sales();
        assertThat(suggested.mapping().tableType()).isEqualTo("expense");
        assertThat(suggested.mapping().headerRow()).isEqualTo(3);
        assertThat(suggested.issues()).extracting("code").contains("MISSING_PERIOD");
        SalesMapping mapping = suggested.mapping();
        assertThat(mapping.columns()).containsEntry("expense_subject", 2).containsEntry("expense_type", 3)
                .containsEntry("expense_amount", 1);
        assertThat(mapping.units()).containsEntry("expense_amount", "FEN");
        var confirmed = json.valueToTree(preview.preview(file, mapping, null, "2026-11"));
        assertThat(confirmed.at("/sales/issues")).isEmpty();
        var month = confirmed.at("/financeSummaries/0");
        assertThat(month.path("period").asText()).isEqualTo("2026-11");
        assertThat(month.path("sourceRows").toString()).isEqualTo("[4,5,6,7,8,9,10,12,13]");
        assertThat(month.path("amount").decimalValue()).isEqualByComparingTo("10571");
    }

    @Test
    void separatesServiceFeesByActualDateAndRejectsTheEntireFileOnOneInvalidAmount() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Service");
            row(sheet, 1, "售后服务表");
            row(sheet, 2, "工单编号", "服务日期", "售后费用（万元）", "退款金额（元）");
            row(sheet, 3, "T-202612", "2026-11-12", 0.06, 999);
            row(sheet, 4, "T-202611", "2026-10-11", 0.03, 987);
            row(sheet, 5, "合计", "", 0.09);
            var view = preview.preview(SalesWorkbookTest.file(book), null, null, "2026-12");
            var mapping = view.sales().mapping();
            assertThat(mapping.tableType()).isEqualTo("after_sales");
            assertThat(mapping.columns()).containsEntry("after_sales_fee", 3).containsEntry("service_no", 1);
            assertThat(view.sales().issues()).isEmpty();
            assertThat(view.financeSummaries()).extracting("period").containsExactly("2026-10", "2026-11");
            assertThat(view.financeSummaries().getLast().amount()).isEqualByComparingTo("600");
            assertThat(view.financeSummaries().getLast().sourceRows()).containsExactly(3);
            row(sheet, 6, "T-99", "2026-11-21", "");
            var bad = preview.preview(SalesWorkbookTest.file(book), mapping, null, "2026-12");
            assertThat(bad.sales().issues()).extracting("row").containsExactly(6);
            assertThat(bad.financeSummaries()).isEmpty();
        }
    }

    @Test
    void rejectsUnknownVariableAccountsAndCannotUseARefundColumnForServiceFees() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Fees");
            row(sheet, 1, "费用科目", "科目类型", "金额（元）");
            row(sheet, 2, "未分类", "可变", 2);
            var invalid = preview.preview(SalesWorkbookTest.file(book), null, null, "2026-11");
            assertThat(invalid.sales().issues()).extracting("code").containsExactly("UNKNOWN_EXPENSE");
            assertThat(invalid.sales().issues().getFirst().row()).isEqualTo(2);
            assertThat(invalid.financeSummaries()).isEmpty();
        }
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Support");
            row(sheet, 1, "工单编号", "退款金额", "售后费用");
            row(sheet, 2, "S01", 9000, 0);
            var file = SalesWorkbookTest.file(book);
            var mapping = preview.preview(file, null, null, "2026-11").sales().mapping();
            var wrong = new SalesMapping(mapping.sheet(), mapping.headerRow(), java.util.Map.of("after_sales_fee", 2),
                    mapping.units(), mapping.layout(), mapping.tableType());
            var invalid = preview.preview(file, wrong, null, "2026-11");
            assertThat(invalid.sales().issues()).extracting("code").contains("INVALID_COLUMN");
            assertThat(invalid.financeSummaries()).isEmpty();
        }
    }

    @Test
    void acceptsAnExplicitlyReviewedServiceAmountWhenTheHeadingDoesNotIdentifyItsPurpose() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Support");
            row(sheet, 1, "工单号", "金额（分）");
            row(sheet, 2, "S01", 1200);
            var file = SalesWorkbookTest.file(book);
            var choice = new SalesMapping("Support", 1, null, null, null, "after_sales");
            var review = preview.preview(file, choice, null, "2026-11").sales();
            assertThat(review.issues()).extracting("field").contains("after_sales_fee");
            var confirmed = new SalesMapping("Support", 1, java.util.Map.of("after_sales_fee", 2),
                    java.util.Map.of("after_sales_fee", "FEN"), review.mapping().layout(), "after_sales");
            var verified = preview.preview(file, confirmed, null, "2026-11");
            assertThat(verified.sales().issues()).isEmpty();
            assertThat(verified.financeSummaries().getFirst().amount()).isEqualByComparingTo("12");
        }
    }

    static MockMultipartFile service(int amount) throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Support");
            row(sheet, 1, "售后服务表");
            row(sheet, 2, "工单编号", "售后类型", "售后费用（元）");
            row(sheet, 3, "Ticket-20261001", "退换", 200);
            row(sheet, 4, "Ticket-20261002", "维修", amount - 200);
            row(sheet, 5, "总计", "", amount);
            return new MockMultipartFile("file", "support.xlsx", "application/octet-stream",
                    SalesWorkbookTest.file(book).getBytes());
        }
    }

    static MockMultipartFile expenses(int platform, Integer management) throws Exception {
        try (var book = new XSSFWorkbook()) {
            row(book.createSheet("Notes"), 1, "Read first");
            var sheet = book.createSheet("Ledger");
            row(sheet, 1, "费用明细表");
            row(sheet, 3, "费用金额（分）", "费用科目", "科目类型");
            row(sheet, 4, platform * 100, "平台扣费", "可变");
            row(sheet, 5, 200000, "推广投流", "可变");
            row(sheet, 6, 60000, "包装费", "可变");
            row(sheet, 7, 100000, "物流费", "可变");
            row(sheet, 8, 10000, "售后费用", "可变");
            row(sheet, 9, 50000, "售后费用", "可变");
            row(sheet, 10, 150000, "销售费用", "可变");
            row(sheet, 11, 750000, "可变费用合计", "可变");
            if (management != null) row(sheet, 12, management * 100, "办公室租金", "管理");
            row(sheet, 13, 40000, "研发费用", "研发");
            row(sheet, 14, 267100, "小计", "管理");
            row(sheet, 15, 1057100, "合计");
            return new MockMultipartFile("file", "expenses.xlsx", "application/octet-stream",
                    SalesWorkbookTest.file(book).getBytes());
        }
    }
}

package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SalesWorkbookTest {

    private final ObjectMapper json = new ObjectMapper();
    private final ExcelPreviewService preview = new ExcelPreviewService(org.mockito.Mockito.mock(ImportFileMapper.class), json);

    @Test
    void previewsTheSamePaidSalesAcrossDifferentSheetPositionsHeadersAndUnits() throws Exception {
        JsonNode first = json.valueToTree(preview.preview(workbook(false)));
        JsonNode second = json.valueToTree(preview.preview(workbook(true)));

        assertThat(second.at("/sales/suggested").asBoolean()).isTrue();
        assertThat(second.at("/sales/mapping/sheet").asText()).isEqualTo("Records");
        assertThat(second.at("/sales/mapping/headerRow").asInt()).isEqualTo(4);
        assertThat(second.at("/sales/mapping/columns/order_no").asInt()).isEqualTo(3);
        assertThat(second.at("/sales/mapping/columns/gross_gmv").asInt()).isEqualTo(2);
        assertThat(second.at("/sales/mapping/units/gross_gmv").asText()).isEqualTo("FEN");
        assertThat(second.at("/sales/mapping/units/refund_amount").asText()).isEqualTo("CNY");
        assertThat(second.at("/sheets/1/headers/2").asText()).isEqualTo("订单编号");
        for (JsonNode result : new JsonNode[]{first, second}) {
            assertThat(result.at("/sales/issues")).isEmpty();
            assertThat(result.at("/sales/summary/period").asText()).isEqualTo("2026-11");
            assertThat(result.at("/sales/summary/rowCount").asInt()).isEqualTo(2);
            assertThat(result.at("/sales/summary/grossGmv").decimalValue()).isEqualByComparingTo("113.25");
            assertThat(result.at("/sales/summary/refundAmount").decimalValue()).isEqualByComparingTo("13.25");
        }
        assertThat(first.at("/sales/summary/sourceRows").toString()).isEqualTo("[2,3]");
        assertThat(second.at("/sales/summary/sourceRows").toString()).isEqualTo("[5,8]");
    }

    @Test
    void flagsDuplicateMissingAmbiguousAndNetColumnsInsteadOfGuessing() throws Exception {
        try (var book = new XSSFWorkbook()) {
            Sheet sheet = book.createSheet("Sales");
            row(sheet, 1, "订单号", "订单日", "用户ID", "客户编号", "渠道", "净GMV（含税）", "退款金额（元/分）");
            var result = json.valueToTree(preview.preview(file(book)));
            assertThat(result.at("/sales/summary").isNull()).isTrue();
            assertThat(result.at("/sales/issues").toString())
                    .contains("DUPLICATE", "user_id", "MISSING", "product_code", "AMBIGUOUS_AMOUNT", "gross_gmv",
                            "AMBIGUOUS_UNIT", "refund_amount");
            assertThat(result.at("/sales/mapping/columns").has("gross_gmv")).isFalse();
            assertThat(result.at("/sales/mapping/columns").has("user_id")).isFalse();
        }
    }

    @Test
    void rechecksTheChosenSheetAndHeaderAndOnlyAcceptsDistinctGrossAndRefundColumns() throws Exception {
        var upload = custom("2026-11-09", "1.25", "收入列", "退款金额（元/分）");
        var selected = preview.preview(upload, new SalesMapping("Other", 7, null, null, null), 7L).sales();
        assertThat(selected.mapping().layout()).isNotBlank();
        var columns = new LinkedHashMap<>(selected.mapping().columns());
        var units = Map.of("gross_gmv", "WAN_CNY", "refund_amount", "FEN");
        columns.put("gross_gmv", 6);
        var mapping = new SalesMapping("Other", 7, columns, units, selected.mapping().layout());
        var net = preview.preview(upload, mapping, 7L).sales();
        assertThat(net.issues()).extracting("code").contains("AMBIGUOUS_AMOUNT");
        assertThat(net.summary()).isNull();
        columns.put("gross_gmv", 5);
        assertThat(preview.preview(upload, mapping, 7L).sales().issues()).extracting("code").contains("DUPLICATE");
        columns.put("gross_gmv", 7);
        var corrected = preview.preview(upload, mapping, 7L).sales();
        assertThat(corrected.issues()).isEmpty();
        assertThat(corrected.summary().sourceRows()).containsExactly(8);
        assertThat(corrected.summary().grossGmv()).isEqualByComparingTo("12500");
        assertThat(corrected.summary().refundAmount()).isEqualByComparingTo("10");
        var changed = custom("2026-11-09", "1.25", "新收入列", "退款金额（元/分）");
        assertThat(preview.preview(changed, mapping, 7L).sales().issues()).extracting("code").contains("LAYOUT_CHANGED");
    }

    @Test
    void handlesNativeDatesAndFormattedAmountsButNeverDropsAQuestionableOrder() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Details");
            row(sheet, 2, "类别", "订单号", "订单日期", "渠道", "用户ID", "产品编码", "含税成交额（元）", "退款金额");
            row(sheet, 3, "", "O-1", "", "网店", "U1", "P1", "1,234.56", 0);
            var day = sheet.getRow(2).getCell(2);
            day.setCellValue(java.time.LocalDate.of(2026, 11, 24));
            var style = book.createCellStyle();
            style.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            day.setCellStyle(style);
            row(sheet, 4, "月度合计", "", "", "", "", "", 1234.56, 0);
            var valid = preview.preview(file(book)).sales();
            assertThat(valid.issues()).isEmpty();
            assertThat(valid.summary().sourceRows()).containsExactly(3);
            assertThat(valid.summary().grossGmv()).isEqualByComparingTo("1234.56");
            row(sheet, 5, "", "O-2", "2026-11-25", "网店", "U2", "P1", "1,2", 0);
            var invalid = preview.preview(file(book)).sales();
            assertThat(invalid.summary()).isNull();
            assertThat(invalid.issues()).extracting("row").containsExactly(5);
        }
    }

    @Test
    void usesAnInternalStatisticalMonthWhenSalesRowsHaveNoDateColumn() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Sales");
            row(sheet, 1, "统计年月：2026年10月");
            row(sheet, 2, "订单号", "用户ID", "产品编码", "含税GMV（元）", "退款金额（元）");
            row(sheet, 3, "O-1", "U1", "P1", 10, 1);
            var sales = preview.preview(file(book)).sales();
            assertThat(sales.issues()).isEmpty();
            assertThat(sales.summary().period()).isEqualTo("2026-10");
            assertThat(sales.businessDate().source()).isEqualTo("INTERNAL_PERIOD");
            assertThat(sales.mapping().columns()).doesNotContainKey("business_date");
        }
    }

    @Test
    void fallsBackToTheImportPeriodOnlyWhenTheWorkbookHasNoDateEvidence() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Sales");
            row(sheet, 1, "订单号", "用户ID", "产品编码", "含税GMV（元）", "退款金额（元）");
            row(sheet, 2, "O-1", "U1", "P1", 10, 1);
            var sales = preview.preview(file(book), null, null, "2026-11").sales();
            assertThat(sales.issues()).isEmpty();
            assertThat(sales.summary().period()).isEqualTo("2026-11");
            assertThat(sales.businessDate().source()).isEqualTo("IMPORT_PERIOD");
        }
    }

    @Test
    void blocksTheWholeSalesFileWhenAnySelectedDateCannotBeParsed() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Sales");
            row(sheet, 1, "订单号", "业务日期", "用户ID", "产品编码", "含税GMV（元）", "退款金额（元）");
            row(sheet, 2, "O-1", "2026-11-01", "U1", "P1", 10, 1);
            row(sheet, 3, "O-2", "", "U2", "P2", 10, 1);
            var sales = preview.preview(file(book)).sales();
            assertThat(sales.summary()).isNull();
            assertThat(sales.issues()).extracting("row").containsExactly(3);
            assertThat(sales.issues()).extracting("code").contains("INVALID_DATE");
        }
    }

    @Test
    void previewsInterleavedSalesRowsAsIndependentMonthlyCandidates() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Sales");
            row(sheet, 1, "订单号", "业务日期", "用户ID", "产品编码", "含税GMV（元）", "退款金额（元）");
            row(sheet, 2, "O-1", "2026-10-01", "U1", "P1", 100, 10);
            row(sheet, 3, "O-2", "2026-11-01", "U2", "P2", 200, 20);
            row(sheet, 4, "O-3", "2026-10-02", "U3", "P3", 300, 30);

            var sales = preview.preview(file(book)).sales();

            assertThat(sales.issues()).isEmpty();
            assertThat(sales.summary()).isNull();
            assertThat(sales.monthlySummaries()).extracting("period")
                    .containsExactly("2026-10", "2026-11");
            assertThat(sales.monthlySummaries().get(0).rowCount()).isEqualTo(2);
            assertThat(sales.monthlySummaries().get(0).grossGmv())
                    .isEqualByComparingTo("400");
            assertThat(sales.monthlySummaries().get(0).refundAmount())
                    .isEqualByComparingTo("40");
            assertThat(sales.monthlySummaries().get(0).sourceRows()).containsExactly(2, 4);
            assertThat(sales.monthlySummaries().get(1).sourceRows()).containsExactly(3);
        }
    }

    @Test
    void changesInUnitNotesInvalidateTheRuleAndConflictsNeedAChoice() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Data");
            row(sheet, 1, "金额单位：万元");
            row(sheet, 2, "订单号", "业务日期", "用户ID", "产品编码", "含税GMV", "退款金额");
            row(sheet, 3, "O-1", "2026-11-24", "U1", "P1", 1.25, 0);
            var first = preview.preview(file(book)).sales();
            assertThat(first.summary().grossGmv()).isEqualByComparingTo("12500");
            sheet.getRow(0).getCell(0).setCellValue("金额单位：元/分");
            var changed = file(book);
            assertThat(preview.preview(changed).sales().issues()).extracting("code").contains("AMBIGUOUS_UNIT");
            assertThat(preview.preview(changed, first.mapping(), 1L).sales().issues()).extracting("code").contains("LAYOUT_CHANGED");
        }
    }

    static MockMultipartFile custom(String date, String amount, String custom, String refund) throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            row(workbook.createSheet("Template"), 1, "订单号", "业务日期", "用户ID", "产品编码", "退款金额", "含税GMV", "平台");
            Sheet sheet = workbook.createSheet("Other");
            row(sheet, 1, "Caption");
            row(sheet, 7, "订单号", "订单日", "用户ID", "产品编码", refund, "净GMV（含税）", custom, "平台");
            row(sheet, 8, "A", date, "U1", "P1", 1000, 12490, amount, "门店");
            return file(workbook);
        }
    }

    static MockMultipartFile workbook(boolean rearranged) throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            if (rearranged) {
                row(workbook.createSheet("Read me"), 1, "说明");
                Sheet sheet = workbook.createSheet("Records");
                row(sheet, 1, "本月销售清单");
                row(sheet, 4, "退款金额（元）", "含税GMV（分）", "订单编号", "商品编码", "渠道", "客户ID", "业务日期", "支付状态");
                row(sheet, 5, 13.25, 1325, "A", "S1", "直营", "U1", "2026/11/02", "全额退款");
                row(sheet, 6, "说明：金额已核对");
                row(sheet, 7, "小计", 1325);
                row(sheet, 8, 0, 10000, "B", "S2", "门店", "U2", "2026/11/03", "已支付");
                row(sheet, 9, 0, 9999, "C", "S2", "门店", "U2", "2026/11/03", "未支付");
                row(sheet, 10, 13.25, 11325, "合计");
            } else {
                Sheet sheet = workbook.createSheet("Data");
                row(sheet, 1, "订单号", "订单日期", "平台", "用户ID", "产品编码", "GMV（含税）", "退款金额", "净GMV（含税）");
                row(sheet, 2, "A", "2026-11-02", "直营", "U1", "S1", 13.25, 13.25, 0);
                row(sheet, 3, "B", "2026-11-03", "门店", "U2", "S2", 100, 0, 100);
            }
            return file(workbook);
        }
    }

    static MockMultipartFile multiMonth(boolean invalidDate) throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Sales");
            row(sheet, 1, "订单号", "业务日期", "用户ID", "产品编码", "含税GMV（元）", "退款金额（元）");
            row(sheet, 2, "O-1", "2026-10-01", "U1", "P1", 100, 10);
            row(sheet, 3, "O-2", "2026-11-01", "U2", "P2", 200, 20);
            row(sheet, 4, "O-3", invalidDate ? "" : "2026-10-02", "U3", "P3", 300, 30);
            return file(workbook);
        }
    }

    static MockMultipartFile file(XSSFWorkbook workbook) throws Exception {
        var output = new ByteArrayOutputStream();
        workbook.write(output);
        return new MockMultipartFile("file", "sales.xlsx", "application/octet-stream", output.toByteArray());
    }

    static void row(Sheet sheet, int number, Object... values) {
        var row = sheet.createRow(number - 1);
        for (int i = 0; i < values.length; i++) {
            if (values[i] instanceof Number value) {
                row.createCell(i).setCellValue(value.doubleValue());
            } else {
                row.createCell(i).setCellValue((String) values[i]);
            }
        }
    }
}

package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO;
import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.buukle.agent.insight.module.datasource.service.ExcelPreviewService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcelPreviewServiceTest {

    private final ExcelPreviewService service = new ExcelPreviewService(
            org.mockito.Mockito.mock(ImportFileMapper.class), new ObjectMapper());

    @Test
    void previewsHeadersRowsAndColumnTypes() throws Exception {
        byte[] bytes = workbook();
        MockMultipartFile file = new MockMultipartFile(
                "file", "orders.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);

        WorkbookPreviewVO preview = service.preview(file);

        assertEquals("orders.xlsx", preview.fileName());
        assertEquals(1, preview.sheets().size());
        WorkbookPreviewVO.SheetPreviewVO sheet = preview.sheets().get(0);
        assertEquals("Orders", sheet.name());
        assertEquals(3, sheet.headers().size());
        assertEquals(2, sheet.rows().size());
        assertEquals("NUMBER", sheet.columns().get(1).type());
        assertTrue(sheet.columns().get(1).sampleValues().contains("120.5"));
    }

    @Test
    void rejectsUnsupportedExtension() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "orders.csv", "text/csv", new byte[] {1, 2, 3});
        assertThrows(IllegalArgumentException.class, () -> service.preview(file));
    }

    private static byte[] workbook() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Orders");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("Order");
            header.createCell(1).setCellValue("Amount");
            header.createCell(2).setCellValue("Customer");

            var first = sheet.createRow(1);
            first.createCell(0).setCellValue("SO-1");
            first.createCell(1).setCellValue(120.5);
            first.createCell(2).setCellValue("C1");

            var second = sheet.createRow(2);
            second.createCell(0).setCellValue("SO-2");
            second.createCell(1).setCellValue(80);
            second.createCell(2).setCellValue("C2");

            workbook.write(output);
            return output.toByteArray();
        }
    }
}

package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetImportService;
import com.buukle.agent.insight.module.datasource.dto.LedgerImportResultVO;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LedgerWorkbookImportServiceTest {

    private final PackRegistry packRegistry = mock(PackRegistry.class);
    private final DatasetImportService datasetImportService = mock(DatasetImportService.class);
    private final LedgerWorkbookImportService service =
            new LedgerWorkbookImportService(packRegistry, datasetImportService);
    private final AtomicLong ids = new AtomicLong(100);

    private void stubManifest() {
        PackManifest.DatasetBinding sales = new PackManifest.DatasetBinding(
                "sales_order_detail", "销售订单明细", "sales_order_detail", "期间", null);
        PackManifest.DatasetBinding product = new PackManifest.DatasetBinding(
                "product", "产品档案", "product", "", null);
        PackManifest manifest = new PackManifest("operations-ledger", "Ledger", "1.0.0", "1.0",
                "ACTIVE", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(sales, product));
        when(packRegistry.require(LedgerWorkbookImportService.LEDGER_PACK)).thenReturn(manifest);
    }

    private void stubSave() {
        when(datasetImportService.save(anyLong(), anyLong(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    DatasetImportService.Sheet sheet = invocation.getArgument(4);
                    long id = ids.incrementAndGet();
                    return new DatasetVersionVO(id, id + 1000, sheet.name(), "v" + id, "RELEASED",
                            sheet.asOf(), (long) sheet.rows().size(), "tester", null);
                });
    }

    private static byte[] workbook(boolean badPeriod) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sales = workbook.createSheet("销售订单明细");
            Row header = sales.createRow(0);
            header.createCell(0).setCellValue("订单行编码");
            header.createCell(1).setCellValue("期间");
            header.createCell(2).setCellValue("订单金额_元");
            row(sales, 1, "L1", "2026-06", "100");
            row(sales, 2, "L2", "2026-07", "200");
            row(sales, 3, "L3", badPeriod ? "2026-13" : "2026-06", "50");
            Sheet product = workbook.createSheet("产品档案");
            Row ph = product.createRow(0);
            ph.createCell(0).setCellValue("产品编码");
            ph.createCell(1).setCellValue("名称");
            Row pr = product.createRow(1);
            pr.createCell(0).setCellValue("P1");
            pr.createCell(1).setCellValue("洗碗机D12");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private static void row(Sheet sheet, int index, String code, String period, String amount) {
        Row row = sheet.createRow(index);
        row.createCell(0).setCellValue(code);
        row.createCell(1).setCellValue(period);
        row.createCell(2).setCellValue(amount);
    }

    @Test
    void splitsSheetByBusinessMonthAndLandsArchiveOnce() throws Exception {
        stubManifest();
        stubSave();
        LedgerImportResultVO result = service.importBytes(workbook(false), "ledger.xlsx", 1L, 9L, "tester");

        assertThat(result.tablesImported()).isEqualTo(2);
        assertThat(result.versionsCreated()).isEqualTo(3);
        assertThat(result.rowsImported()).isEqualTo(4);
        assertThat(result.tables()).filteredOn(t -> t.objectType().equals("sales_order_detail"))
                .extracting(LedgerImportResultVO.LandedTable::period)
                .containsExactly("2026-06", "2026-07");
        assertThat(result.tables()).filteredOn(t -> t.objectType().equals("product"))
                .singleElement().satisfies(t -> assertThat(t.period()).isNull());

        ArgumentCaptor<DatasetImportService.Sheet> captor =
                ArgumentCaptor.forClass(DatasetImportService.Sheet.class);
        verify(datasetImportService, org.mockito.Mockito.times(3))
                .save(eq(1L), eq(9L), eq("tester"), any(), captor.capture());
        assertThat(captor.getAllValues()).filteredOn(s -> s.entity().equals("sales_order_detail"))
                .satisfiesExactly(
                        s -> {
                            assertThat(s.asOf()).isEqualTo(LocalDate.of(2026, 6, 1));
                            assertThat(s.rows()).hasSize(2);
                        },
                        s -> {
                            assertThat(s.asOf()).isEqualTo(LocalDate.of(2026, 7, 1));
                            assertThat(s.rows()).hasSize(1);
                        });
    }

    @Test
    void rejectsWholeFileWhenAnyPeriodInvalid() throws Exception {
        stubManifest();
        stubSave();
        assertThatThrownBy(() -> service.importBytes(workbook(true), "ledger.xlsx", 1L, 9L, "tester"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("rejected");
        verify(datasetImportService, never()).save(anyLong(), anyLong(), any(), any(), any());
    }
}

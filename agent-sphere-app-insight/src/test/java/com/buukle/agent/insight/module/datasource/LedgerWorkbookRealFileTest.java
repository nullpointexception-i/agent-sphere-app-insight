package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetImportService;
import com.buukle.agent.insight.module.datasource.dto.LedgerImportResultVO;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Parses the real ledger workbook through the actual pack manifest. Skipped unless
 * {@code -Dledger.workbook=<path>} points at the workbook; no database is required because
 * landing is mocked. Provides ticket 01 evidence that every bound sheet recognizes and splits.
 */
class LedgerWorkbookRealFileTest {

    @Test
    void realWorkbookParsesAndSplitsByMonth() throws Exception {
        String path = System.getProperty("ledger.workbook");
        Assumptions.assumeTrue(path != null && Files.exists(Path.of(path)),
                "set -Dledger.workbook to run the real-file parse");
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.reload();
        DatasetImportService landing = mock(DatasetImportService.class);
        AtomicLong ids = new AtomicLong(1);
        when(landing.save(anyLong(), anyLong(), any(), any(), any())).thenAnswer(invocation -> {
            DatasetImportService.Sheet sheet = invocation.getArgument(4);
            long id = ids.incrementAndGet();
            return new DatasetVersionVO(id, id, sheet.name(), "v" + id, "RELEASED",
                    sheet.asOf(), (long) sheet.rows().size(), "tester", null);
        });
        LedgerWorkbookImportService service = new LedgerWorkbookImportService(registry, landing);
        byte[] content = Files.readAllBytes(Path.of(path));

        LedgerImportResultVO result = service.importBytes(content, "ledger.xlsx", 1L, 9L, "tester");

        assertThat(result.tablesImported()).isGreaterThanOrEqualTo(40);
        assertThat(result.versionsCreated()).isGreaterThan(result.tablesImported());
        assertThat(result.rowsImported()).isGreaterThan(1000);
        assertThat(result.tables()).anyMatch(t -> t.objectType().equals("sales_order_detail")
                && "2026-10".equals(t.period()));
        assertThat(result.tables()).anyMatch(t -> t.objectType().equals("monthly_goal"));
    }
}

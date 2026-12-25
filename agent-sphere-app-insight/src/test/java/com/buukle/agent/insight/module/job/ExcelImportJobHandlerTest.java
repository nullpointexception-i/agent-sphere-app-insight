package com.buukle.agent.insight.module.job;

import com.buukle.agent.insight.module.datasource.dto.ImportResultVO;
import com.buukle.agent.insight.module.datasource.entity.ImportFile;
import com.buukle.agent.insight.module.datasource.enums.ImportFileStatus;
import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.buukle.agent.insight.module.datasource.mapper.ImportResultMapper;
import com.buukle.agent.insight.module.datasource.service.BatchImportService;
import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.handler.ExcelImportJobHandler;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.pack.PackDatasetBindingService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExcelImportJobHandlerTest {

    private final ImportFileMapper fileMapper = mock(ImportFileMapper.class);
    private final ImportResultMapper resultMapper = mock(ImportResultMapper.class);
    private final ExcelImportService excelImportService = mock(ExcelImportService.class);
    private final BatchImportService batchImportService = mock(BatchImportService.class);
    private final JobService jobService = mock(JobService.class);
    private final PackRegistry packRegistry = mock(PackRegistry.class);
    private final PackDatasetBindingService bindingService = mock(PackDatasetBindingService.class);
    private final ExcelImportJobHandler handler = new ExcelImportJobHandler(fileMapper,
            resultMapper, excelImportService, batchImportService, jobService,
            packRegistry, bindingService);

    @Test
    void bindsImportedSheetToPackObjectType() {
        Job job = new Job();
        job.setId(1L);
        job.setTenantId(1L);
        ImportFile file = new ImportFile();
        file.setId(2L);
        file.setBatchId(3L);
        file.setTenantId(1L);
        file.setFileName("orders.xlsx");
        file.setStatus(ImportFileStatus.PENDING.name());
        file.setContent(new byte[] {1, 2, 3});
        when(fileMapper.selectById(2L)).thenReturn(file);
        when(excelImportService.listDataSheets(any(), any(Boolean.class)))
                .thenReturn(List.of("Orders"));
        when(excelImportService.importWorkbook(any(byte[].class), any(), any(), any(), any(),
                any(), any(), any(), any())).thenReturn(new ImportResultVO(1L, 2L, "v1", 1, List.of()));
        PackManifest.DatasetBinding binding = new PackManifest.DatasetBinding(
                "order_line", "Orders", "order_line", "period", null);
        PackManifest manifest = new PackManifest("manufacturing", "Manufacturing",
                "1.0.0", ">=1.0 <2.0", "ACTIVE", List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(binding));
        when(packRegistry.require("manufacturing")).thenReturn(manifest);

        handler.execute(job, new JobPayload(null, null, null, null, 3L, 2L,
                true, "manufacturing", true));

        verify(bindingService).bind(1L, "manufacturing", "order_line", 1L, 2L,
                "Orders", "order_line", "period");
    }
}

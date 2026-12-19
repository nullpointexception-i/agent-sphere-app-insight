package com.buukle.agent.insight.module.job.handler;

import com.buukle.agent.insight.module.datasource.dto.ImportResultVO;
import com.buukle.agent.insight.module.datasource.entity.ImportFile;
import com.buukle.agent.insight.module.datasource.entity.ImportResult;
import com.buukle.agent.insight.module.datasource.enums.ImportFileStatus;
import com.buukle.agent.insight.module.datasource.enums.ImportResultStatus;
import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.buukle.agent.insight.module.datasource.mapper.ImportResultMapper;
import com.buukle.agent.insight.module.datasource.service.BatchImportService;
import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.job.dto.JobPayload;
import com.buukle.agent.insight.module.job.entity.Job;
import com.buukle.agent.insight.module.job.service.JobHandler;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.job.service.JobTypes;
import com.buukle.agent.insight.pack.PackDatasetBindingService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/** Imports all (or the first) sheets of one uploaded workbook. */
@Component
public class ExcelImportJobHandler implements JobHandler {

    private static final int PROGRESS_START = 5;
    private static final int PROGRESS_SPAN = 90;
    private static final int MAX_MESSAGE = 1000;

    private final ImportFileMapper fileMapper;
    private final ImportResultMapper resultMapper;
    private final ExcelImportService excelImportService;
    private final BatchImportService batchImportService;
    private final JobService jobService;
    private final PackRegistry packRegistry;
    private final PackDatasetBindingService datasetBindingService;

    public ExcelImportJobHandler(ImportFileMapper fileMapper, ImportResultMapper resultMapper,
                                 ExcelImportService excelImportService,
                                 BatchImportService batchImportService,
                                 JobService jobService, PackRegistry packRegistry,
                                 PackDatasetBindingService datasetBindingService) {
        this.fileMapper = fileMapper;
        this.resultMapper = resultMapper;
        this.excelImportService = excelImportService;
        this.batchImportService = batchImportService;
        this.jobService = jobService;
        this.packRegistry = packRegistry;
        this.datasetBindingService = datasetBindingService;
    }

    @Override
    public String type() {
        return JobTypes.EXCEL_IMPORT;
    }

    @Override
    public void execute(Job job, JobPayload payload) {
        if (payload == null || payload.importFileId() == null || payload.batchId() == null) {
            throw new IllegalArgumentException("batchId and importFileId are required");
        }
        ImportFile file = fileMapper.selectById(payload.importFileId());
        if (file == null || !job.getTenantId().equals(file.getTenantId())) {
            throw new IllegalArgumentException("import file not found");
        }
        if (terminal(file.getStatus())) {
            return;
        }
        file.setStatus(ImportFileStatus.RUNNING.name());
        file.setMessage(null);
        file.setUpdatedAt(LocalDateTime.now());
        fileMapper.updateById(file);

        byte[] content = file.getContent();
        if (content == null || content.length == 0) {
            failFile(file, "uploaded file content is missing");
            return;
        }
        var sales = batchImportService.salesMapping(file);
        boolean importAllSheets = Boolean.TRUE.equals(payload.importAllSheets());
        PackManifest packManifest;
        try {
            packManifest = sales == null ? resolvePack(payload) : null;
        } catch (RuntimeException e) {
            failFile(file, e.getMessage());
            return;
        }
        List<String> sheets;
        try {
            sheets = sales == null ? excelImportService.listDataSheets(content, importAllSheets)
                    : List.of(sales.sheet());
        } catch (IllegalArgumentException e) {
            failFile(file, e.getMessage());
            return;
        }
        file.setSheetsTotal(sheets.size());
        file.setUpdatedAt(LocalDateTime.now());
        fileMapper.updateById(file);
        jobService.progress(job.getId(), PROGRESS_START,
                "importing " + sheets.size() + " sheet(s)");

        String baseName = stripExtension(file.getFileName());
        int succeeded = 0;
        int failed = 0;
        if (sales != null) {
            if (jobService.isCancelled(job.getId())) {
                failFile(file, "cancelled");
                return;
            }
            try {
                if (sales.fulfillment()) {
                    var months = excelImportService.importFulfillment(content, file.getFileName(), sales, payload.period(),
                            file.getTenantId(), file.getCreatedBy(), file.getCreatedByName());
                    file.setSheetsTotal(months.size());
                    for (var month : months) {
                        String label = months.size() == 1 ? sales.sheet() : sales.sheet() + " / " + month.period();
                        recordResult(file, label, ImportResultStatus.SUCCEEDED, month.version(), null);
                    }
                    succeeded = months.size();
                } else if (sales.cost()) {
                    var cost = excelImportService.importCost(content, file.getFileName(), sales, payload.period(),
                            file.getTenantId(), file.getCreatedBy(), file.getCreatedByName());
                    recordResult(file, sales.sheet(), ImportResultStatus.SUCCEEDED, cost, null);
                    succeeded = 1;
                } else if (sales.finance()) {
                    var imported = excelImportService.importFinanceByMonth(content, file.getFileName(), sales,
                            payload.period(), file.getTenantId(), file.getCreatedBy(), file.getCreatedByName());
                    file.setSheetsTotal(imported.size());
                    for (var monthly : imported) {
                        String name = imported.size() == 1 ? sales.sheet() : sales.sheet() + " / " + monthly.period();
                        recordResult(file, name, ImportResultStatus.SUCCEEDED, monthly.version(), null);
                    }
                    succeeded = imported.size();
                } else if (sales.budget()) {
                    var imported = excelImportService.importBudgetByMonth(content, file.getFileName(), sales,
                            payload.period(), file.getTenantId(), file.getCreatedBy(), file.getCreatedByName());
                    file.setSheetsTotal(imported.size());
                    for (var monthly : imported) {
                        String name = imported.size() == 1 ? sales.sheet() : sales.sheet() + " / " + monthly.period();
                        recordResult(file, name, ImportResultStatus.SUCCEEDED, monthly.version(), null);
                    }
                    succeeded = imported.size();
                } else {
                    List<ExcelImportService.MonthlySalesImport> imported = excelImportService.importSalesByMonth(
                            content, file.getFileName(), sales, payload.period(), file.getTenantId(),
                            file.getCreatedBy(), file.getCreatedByName());
                    file.setSheetsTotal(imported.size());
                    batchImportService.recordSalesSummaries(file,
                            imported.stream().map(ExcelImportService.MonthlySalesImport::summary).toList());
                    for (var monthly : imported) {
                        String resultSheet = imported.size() == 1
                                ? sales.sheet() : sales.sheet() + " / " + monthly.summary().period();
                        recordResult(file, resultSheet,
                                ImportResultStatus.SUCCEEDED, monthly.version(), null);
                    }
                    succeeded = imported.size();
                }
            } catch (Exception e) {
                recordResult(file, sales.sheet(), ImportResultStatus.FAILED, null, e.getMessage());
                failed = 1;
            }
        } else {
            for (int index = 0; index < sheets.size(); index++) {
                String sheet = sheets.get(index);
                if (jobService.isCancelled(job.getId())) {
                    failFile(file, "cancelled");
                    return;
                }
                String datasetName = sheets.size() > 1
                        ? baseName + " / " + sheet : baseName;
                try {
                    ImportResultVO imported = excelImportService.importWorkbook(content, file.getFileName(), datasetName,
                            sheet, payload.period(), file.getTenantId(), file.getCreatedBy(), file.getCreatedByName(),
                            payload.packCode());
                    bindPackSheet(file, payload.packCode(), packManifest, sheet, imported);
                    recordResult(file, sheet, ImportResultStatus.SUCCEEDED, imported, null);
                    succeeded++;
                } catch (Exception e) {
                    recordResult(file, sheet, ImportResultStatus.FAILED, null, e.getMessage());
                    failed++;
                }
                file.setSheetsSucceeded(succeeded);
                file.setSheetsFailed(failed);
                file.setUpdatedAt(LocalDateTime.now());
                fileMapper.updateById(file);
                int progress = PROGRESS_START + (index + 1) * PROGRESS_SPAN / sheets.size();
                jobService.progress(job.getId(), progress,
                        "processed " + (index + 1) + "/" + sheets.size() + " sheet(s)");
            }
        }
        file.setSheetsSucceeded(succeeded);
        file.setSheetsFailed(failed);
        file.setUpdatedAt(LocalDateTime.now());
        fileMapper.updateById(file);

        String finalStatus;
        if (succeeded == 0) {
            finalStatus = ImportFileStatus.FAILED.name();
        } else if (failed == 0) {
            finalStatus = ImportFileStatus.SUCCEEDED.name();
        } else {
            finalStatus = ImportFileStatus.PARTIAL.name();
        }
        file.setStatus(finalStatus);
        file.setMessage(succeeded + "/" + sheets.size() + " sheets succeeded");
        file.setContent(null);
        file.setFinishedAt(LocalDateTime.now());
        file.setUpdatedAt(LocalDateTime.now());
        fileMapper.updateById(file);
        batchImportService.refresh(file.getBatchId());
    }

    private PackManifest resolvePack(JobPayload payload) {
        if (!Boolean.TRUE.equals(payload.autoBindPack())
                || !StringUtils.hasText(payload.packCode())) {
            return null;
        }
        return packRegistry.require(payload.packCode());
    }

    private void bindPackSheet(ImportFile file, String packCode, PackManifest manifest,
                               String sheet, ImportResultVO imported) {
        if (manifest == null || !StringUtils.hasText(packCode) || imported == null) {
            return;
        }
        manifest.datasets().stream()
                .filter(binding -> binding.sheetName().equals(sheet))
                .findFirst()
                .ifPresent(binding -> datasetBindingService.bind(file.getTenantId(), packCode,
                        binding.objectType(), imported.datasetId(),
                        imported.datasetVersionId(), sheet, binding.grain(),
                        binding.periodField()));
    }

    private void recordResult(ImportFile file, String sheet, ImportResultStatus status,
                              ImportResultVO imported, String error) {
        ImportResult result = new ImportResult();
        result.setBatchId(file.getBatchId());
        result.setFileId(file.getId());
        result.setTenantId(file.getTenantId());
        result.setSheetName(sheet);
        result.setStatus(status.name());
        if (imported != null) {
            result.setDatasetId(imported.datasetId());
            result.setDatasetVersionId(imported.datasetVersionId());
            result.setVersion(imported.version());
            result.setRowCount((long) imported.rowCount());
        } else {
            result.setRowCount(0L);
            result.setMessage(truncate(error));
        }
        resultMapper.insert(result);
    }

    private void failFile(ImportFile file, String message) {
        file.setStatus(ImportFileStatus.FAILED.name());
        file.setMessage(truncate(message));
        file.setContent(null);
        file.setFinishedAt(LocalDateTime.now());
        file.setUpdatedAt(LocalDateTime.now());
        fileMapper.updateById(file);
        batchImportService.refresh(file.getBatchId());
    }

    private static boolean terminal(String status) {
        if (!StringUtils.hasText(status)) {
            return false;
        }
        String normalized = status.toUpperCase(Locale.ROOT);
        return ImportFileStatus.SUCCEEDED.name().equals(normalized)
                || ImportFileStatus.PARTIAL.name().equals(normalized)
                || ImportFileStatus.FAILED.name().equals(normalized);
    }

    private static String stripExtension(String name) {
        if (name == null) {
            return "workbook";
        }
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String truncate(String message) {
        if (message == null) {
            return "import failed";
        }
        return message.length() <= MAX_MESSAGE ? message : message.substring(0, MAX_MESSAGE);
    }
}

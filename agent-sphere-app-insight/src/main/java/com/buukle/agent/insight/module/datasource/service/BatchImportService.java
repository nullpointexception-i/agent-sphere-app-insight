package com.buukle.agent.insight.module.datasource.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.datasource.dto.ImportBatchVO;
import com.buukle.agent.insight.module.datasource.dto.ImportFileVO;
import com.buukle.agent.insight.module.datasource.dto.ImportSheetResultVO;
import com.buukle.agent.insight.module.datasource.entity.ImportBatch;
import com.buukle.agent.insight.module.datasource.entity.ImportFile;
import com.buukle.agent.insight.module.datasource.entity.ImportResult;
import com.buukle.agent.insight.module.datasource.enums.ImportBatchStatus;
import com.buukle.agent.insight.module.datasource.enums.ImportFileStatus;
import com.buukle.agent.insight.module.datasource.mapper.ImportBatchMapper;
import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.buukle.agent.insight.module.datasource.mapper.ImportResultMapper;
import com.buukle.agent.insight.module.job.dto.JobCreateDTO;
import com.buukle.agent.insight.module.job.dto.JobVO;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.job.service.JobStatuses;
import com.buukle.agent.insight.module.job.service.JobTypes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Persists uploaded workbooks and enqueues one background job per file. */
@Service
public class BatchImportService {

    private static final int MAX_FILES = 30;
    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 50L * 1024 * 1024;
    private static final int LIST_LIMIT = 20;
    private static final int MAX_MESSAGE = 1000;
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}-\\d{2}$");

    private final ImportBatchMapper batchMapper;
    private final ImportFileMapper fileMapper;
    private final ImportResultMapper resultMapper;
    private final JobService jobService;

    public BatchImportService(ImportBatchMapper batchMapper, ImportFileMapper fileMapper,
                              ImportResultMapper resultMapper, JobService jobService) {
        this.batchMapper = batchMapper;
        this.fileMapper = fileMapper;
        this.resultMapper = resultMapper;
        this.jobService = jobService;
    }

    @Transactional
    public ImportBatchVO create(MultipartFile[] files, String period, boolean importAllSheets,
                                Long tenantId, Long userId, String username) {
        return create(files, period, importAllSheets, null, Boolean.FALSE,
                tenantId, userId, username);
    }

    @Transactional
    public ImportBatchVO create(MultipartFile[] files, String period, boolean importAllSheets,
                                String packCode, Boolean autoBindPack,
                                Long tenantId, Long userId, String username) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("at least one file is required");
        }
        if (files.length > MAX_FILES) {
            throw new IllegalArgumentException("at most " + MAX_FILES + " files per batch");
        }
        String effectivePeriod = normalizePeriod(period);

        long totalBytes = 0;
        for (MultipartFile file : files) {
            validateFile(file);
            totalBytes += file.getSize();
        }
        if (totalBytes > MAX_TOTAL_BYTES) {
            throw new IllegalArgumentException("batch exceeds 50 MB");
        }

        LocalDateTime now = LocalDateTime.now();
        ImportBatch batch = new ImportBatch();
        batch.setTenantId(tenantId);
        batch.setStatus(ImportBatchStatus.PENDING.name());
        batch.setTotalFiles(files.length);
        batch.setSucceededFiles(0);
        batch.setFailedFiles(0);
        batch.setImportAllSheets(importAllSheets);
        batch.setPeriod(effectivePeriod);
        batch.setCreatedBy(userId);
        batch.setCreatedByName(username);
        batch.setCreatedAt(now);
        batch.setUpdatedAt(now);
        batchMapper.insert(batch);

        for (MultipartFile file : files) {
            createFile(batch, file, effectivePeriod, importAllSheets, packCode,
                    autoBindPack, userId, username);
        }
        refresh(batch.getId());
        return get(batch.getId(), tenantId);
    }

    private void createFile(ImportBatch batch, MultipartFile source, String period,
                            boolean importAllSheets, String packCode, Boolean autoBindPack,
                            Long userId, String username) {
        String fileName = source.getOriginalFilename() == null
                ? "workbook.xlsx" : source.getOriginalFilename();
        ImportFile file = new ImportFile();
        file.setBatchId(batch.getId());
        file.setTenantId(batch.getTenantId());
        file.setFileName(fileName);
        file.setContentType(source.getContentType());
        file.setSizeBytes(source.getSize());
        file.setStatus(ImportFileStatus.PENDING.name());
        file.setSheetsTotal(0);
        file.setSheetsSucceeded(0);
        file.setSheetsFailed(0);
        file.setCreatedBy(userId);
        file.setCreatedByName(username);
        file.setCreatedAt(LocalDateTime.now());
        try {
            byte[] content = source.getBytes();
            file.setContent(content);
            file.setFileHash(sha256(content));
            fileMapper.insert(file);
            JobVO job = jobService.create(new JobCreateDTO(
                            JobTypes.EXCEL_IMPORT, null, period, null, null, null,
                            batch.getId(), file.getId(), importAllSheets, packCode,
                            autoBindPack),
                    batch.getTenantId(), userId, username);
            file.setJobId(job.id());
            file.setUpdatedAt(LocalDateTime.now());
            fileMapper.updateById(file);
        } catch (Exception e) {
            file.setStatus(ImportFileStatus.FAILED.name());
            file.setMessage(truncate(e.getMessage()));
            file.setContent(null);
            file.setFinishedAt(LocalDateTime.now());
            file.setUpdatedAt(LocalDateTime.now());
            if (file.getId() == null) {
                fileMapper.insert(file);
            } else {
                fileMapper.updateById(file);
            }
        }
    }

    public ImportBatchVO get(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("batchId and tenant are required");
        }
        ImportBatch batch = batchMapper.selectOne(Wrappers.<ImportBatch>lambdaQuery()
                .eq(ImportBatch::getId, id)
                .eq(ImportBatch::getTenantId, tenantId)
                .eq(ImportBatch::getDeleteFlag, false));
        if (batch == null) {
            throw new IllegalArgumentException("import batch not found");
        }
        reconcile(batch);
        List<ImportFile> files = files(batch.getId());
        Map<Long, List<ImportResult>> results = results(batch.getId());
        return toVO(batch, files, results);
    }

    public List<ImportBatchVO> list(Long tenantId, int limit) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        int size = Math.max(1, Math.min(limit, LIST_LIMIT));
        List<ImportBatch> batches = batchMapper.selectList(Wrappers.<ImportBatch>lambdaQuery()
                .eq(ImportBatch::getTenantId, tenantId)
                .eq(ImportBatch::getDeleteFlag, false)
                .orderByDesc(ImportBatch::getId)
                .last("LIMIT " + size));
        List<ImportBatchVO> out = new ArrayList<>();
        for (ImportBatch batch : batches) {
            out.add(toVO(batch, files(batch.getId()), Collections.emptyMap()));
        }
        return out;
    }

    /** Recomputes counters/status after a file reaches a terminal state. */
    @Transactional
    public void refresh(Long batchId) {
        ImportBatch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            return;
        }
        List<ImportFile> files = files(batchId);
        int succeeded = 0;
        int failed = 0;
        boolean running = false;
        boolean pending = false;
        for (ImportFile file : files) {
            String status = StringUtils.hasText(file.getStatus())
                    ? file.getStatus().toUpperCase(Locale.ROOT) : ImportFileStatus.PENDING.name();
            if (ImportFileStatus.SUCCEEDED.name().equals(status)
                    || ImportFileStatus.PARTIAL.name().equals(status)) {
                succeeded++;
            } else if (ImportFileStatus.FAILED.name().equals(status)) {
                failed++;
            } else if (ImportFileStatus.RUNNING.name().equals(status)) {
                running = true;
            } else {
                pending = true;
            }
        }
        batch.setSucceededFiles(succeeded);
        batch.setFailedFiles(failed);
        batch.setUpdatedAt(LocalDateTime.now());
        if (!running && !pending) {
            batch.setFinishedAt(LocalDateTime.now());
            if (failed == 0 && succeeded > 0) {
                batch.setStatus(ImportBatchStatus.SUCCEEDED.name());
            } else if (succeeded == 0) {
                batch.setStatus(ImportBatchStatus.FAILED.name());
            } else {
                batch.setStatus(ImportBatchStatus.PARTIAL.name());
            }
            batch.setMessage(succeeded + "/" + files.size() + " files succeeded");
        } else {
            batch.setStatus(running
                    ? ImportBatchStatus.RUNNING.name() : ImportBatchStatus.PENDING.name());
        }
        batchMapper.updateById(batch);
    }

    private void reconcile(ImportBatch batch) {
        boolean changed = false;
        for (ImportFile file : files(batch.getId())) {
            if (file.getJobId() == null) {
                continue;
            }
            String status = file.getStatus() == null ? "" : file.getStatus().toUpperCase(Locale.ROOT);
            if (!ImportFileStatus.PENDING.name().equals(status)
                    && !ImportFileStatus.RUNNING.name().equals(status)) {
                continue;
            }
            try {
                JobVO job = jobService.get(file.getJobId(), file.getTenantId());
                if (JobStatuses.FAILED.equals(job.status())) {
                    file.setStatus(ImportFileStatus.FAILED.name());
                    file.setMessage(truncate(job.errorMessage()));
                    file.setFinishedAt(LocalDateTime.now());
                    file.setContent(null);
                    file.setUpdatedAt(LocalDateTime.now());
                    fileMapper.updateById(file);
                    changed = true;
                }
            } catch (IllegalArgumentException ignored) {
                // Job record not visible; leave the file as-is.
            }
        }
        if (changed) {
            refresh(batch.getId());
        }
    }

    private List<ImportFile> files(Long batchId) {
        return fileMapper.selectList(Wrappers.<ImportFile>lambdaQuery()
                .eq(ImportFile::getBatchId, batchId)
                .eq(ImportFile::getDeleteFlag, false)
                .orderByAsc(ImportFile::getId));
    }

    private Map<Long, List<ImportResult>> results(Long batchId) {
        return resultMapper.selectList(Wrappers.<ImportResult>lambdaQuery()
                        .eq(ImportResult::getBatchId, batchId)
                        .eq(ImportResult::getDeleteFlag, false)
                        .orderByAsc(ImportResult::getId))
                .stream()
                .collect(Collectors.groupingBy(ImportResult::getFileId));
    }

    private static ImportBatchVO toVO(ImportBatch batch, List<ImportFile> files,
                                      Map<Long, List<ImportResult>> results) {
        List<ImportFileVO> fileVOs = files.stream().map(file -> {
            List<ImportResult> rows = results.getOrDefault(file.getId(), List.of());
            List<ImportSheetResultVO> sheetVOs = rows.stream()
                    .sorted(Comparator.comparing(ImportResult::getId))
                    .map(row -> new ImportSheetResultVO(row.getId(), row.getSheetName(),
                            row.getDatasetId(), row.getDatasetVersionId(), row.getVersion(),
                            row.getRowCount() == null ? 0 : row.getRowCount(),
                            row.getStatus(), row.getMessage()))
                    .toList();
            return new ImportFileVO(file.getId(), file.getFileName(),
                    file.getSizeBytes() == null ? 0 : file.getSizeBytes(),
                    file.getStatus(), file.getMessage(),
                    file.getSheetsTotal() == null ? 0 : file.getSheetsTotal(),
                    file.getSheetsSucceeded() == null ? 0 : file.getSheetsSucceeded(),
                    file.getSheetsFailed() == null ? 0 : file.getSheetsFailed(),
                    file.getJobId(), sheetVOs);
        }).toList();
        return new ImportBatchVO(batch.getId(), batch.getStatus(),
                batch.getTotalFiles() == null ? 0 : batch.getTotalFiles(),
                batch.getSucceededFiles() == null ? 0 : batch.getSucceededFiles(),
                batch.getFailedFiles() == null ? 0 : batch.getFailedFiles(),
                Boolean.TRUE.equals(batch.getImportAllSheets()),
                batch.getPeriod(), batch.getMessage(), batch.getCreatedByName(),
                batch.getCreatedAt(), batch.getFinishedAt(), fileVOs);
    }

    private static void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is required");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("each file must be 20 MB or smaller");
        }
        String name = file.getOriginalFilename();
        if (name == null) {
            throw new IllegalArgumentException("file name is required");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls")) {
            throw new IllegalArgumentException("only .xlsx and .xls are supported");
        }
    }

    private static String normalizePeriod(String period) {
        if (!StringUtils.hasText(period)) {
            return null;
        }
        String trimmed = period.trim();
        if (!PERIOD.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("period must match YYYY-MM");
        }
        return trimmed;
    }

    private static String sha256(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to hash file");
        }
    }

    private static String truncate(String message) {
        if (message == null) {
            return "import failed";
        }
        return message.length() <= MAX_MESSAGE ? message : message.substring(0, MAX_MESSAGE);
    }
}

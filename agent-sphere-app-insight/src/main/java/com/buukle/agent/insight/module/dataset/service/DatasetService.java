package com.buukle.agent.insight.module.dataset.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodsVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lists datasets and versions, and publishes a version for downstream queries. */
@Service
public class DatasetService {

    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String DATASET_STATUS_ACTIVE = "ACTIVE";
    private static final int LIST_LIMIT = 100;

    private final DatasetMapper datasetMapper;
    private final DatasetVersionMapper datasetVersionMapper;

    public DatasetService(DatasetMapper datasetMapper, DatasetVersionMapper datasetVersionMapper) {
        this.datasetMapper = datasetMapper;
        this.datasetVersionMapper = datasetVersionMapper;
    }

    public List<DatasetVO> datasets(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        List<Dataset> datasets = datasetMapper.selectList(Wrappers.<Dataset>lambdaQuery()
                .eq(Dataset::getTenantId, tenantId)
                .eq(Dataset::getDeleteFlag, false)
                .orderByDesc(Dataset::getId)
                .last("LIMIT " + LIST_LIMIT));
        Map<Long, List<DatasetVersion>> versions = versionsByDataset(tenantId);
        return datasets.stream().map(dataset -> {
            List<DatasetVersion> items = versions.getOrDefault(dataset.getId(), List.of());
            DatasetVersion latest = items.stream()
                    .max(Comparator.comparing(DatasetVersion::getId))
                    .orElse(null);
            return new DatasetVO(dataset.getId(), dataset.getName(), dataset.getEntity(),
                    dataset.getStatus(), items.size(),
                    latest == null ? null : latest.getVersion(),
                    latest == null ? null : latest.getStatus(),
                    latest == null ? null : latest.getAsOf(),
                    latest == null ? null : latest.getRowCount(),
                    dataset.getUpdatedAt() == null ? dataset.getCreatedAt() : dataset.getUpdatedAt());
        }).toList();
    }

    /**
     * Returns one entry per published month. A month may contain several sheet versions,
     * so the representative version is the one with the most rows (ties go to the newest id).
     */
    public DatasetPeriodsVO periods(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        List<DatasetVersion> versions = datasetVersionMapper.selectList(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getStatus, STATUS_PUBLISHED)
                        .eq(DatasetVersion::getDeleteFlag, false));
        Map<String, DatasetVersion> representative = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (DatasetVersion version : versions) {
            String period = periodOf(version);
            if (period == null) {
                continue;
            }
            counts.merge(period, 1, Integer::sum);
            DatasetVersion current = representative.get(period);
            if (current == null || isBetterRepresentative(version, current)) {
                representative.put(period, version);
            }
        }
        List<DatasetPeriodVO> items = representative.entrySet().stream()
                .map(entry -> new DatasetPeriodVO(
                        entry.getKey(),
                        entry.getValue().getAsOf(),
                        entry.getValue().getId(),
                        entry.getValue().getVersion(),
                        entry.getValue().getRowCount(),
                        counts.getOrDefault(entry.getKey(), 0)))
                .sorted(Comparator.comparing(DatasetPeriodVO::period).reversed())
                .toList();
        List<String> periods = items.stream().map(DatasetPeriodVO::period).toList();
        return new DatasetPeriodsVO(periods, periods.isEmpty() ? null : periods.get(0), items);
    }

    private static String periodOf(DatasetVersion version) {
        if (version.getAsOf() != null) {
            return YearMonth.from(version.getAsOf()).toString();
        }
        if (version.getCreatedAt() != null) {
            return YearMonth.from(version.getCreatedAt()).toString();
        }
        return null;
    }

    private static boolean isBetterRepresentative(DatasetVersion candidate, DatasetVersion current) {
        long candidateRows = candidate.getRowCount() == null ? 0L : candidate.getRowCount();
        long currentRows = current.getRowCount() == null ? 0L : current.getRowCount();
        if (candidateRows != currentRows) {
            return candidateRows > currentRows;
        }
        return candidate.getId() != null && current.getId() != null
                && candidate.getId() > current.getId();
    }

    @Transactional
    public int backfillPeriod(Long tenantId, String period) {
        if (tenantId == null || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant and period are required");
        }
        YearMonth month;
        try {
            month = YearMonth.parse(period.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("period must be yyyy-MM");
        }
        List<DatasetVersion> versions = datasetVersionMapper.selectList(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false)
                        .isNull(DatasetVersion::getAsOf));
        LocalDate asOf = month.atEndOfMonth();
        for (DatasetVersion version : versions) {
            version.setAsOf(asOf);
            version.setUpdatedAt(LocalDateTime.now());
            datasetVersionMapper.updateById(version);
        }
        return versions.size();
    }

    public List<DatasetVersionVO> versions(Long tenantId, Long datasetId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        List<DatasetVersion> versions = datasetVersionMapper.selectList(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false)
                        .eq(datasetId != null, DatasetVersion::getDatasetId, datasetId)
                        .orderByDesc(DatasetVersion::getId)
                        .last("LIMIT " + LIST_LIMIT));
        Map<Long, String> names = new HashMap<>();
        for (Dataset dataset : datasetMapper.selectBatchIds(
                versions.stream().map(DatasetVersion::getDatasetId).distinct().toList())) {
            if (dataset != null && tenantId.equals(dataset.getTenantId())) {
                names.put(dataset.getId(), dataset.getName());
            }
        }
        return versions.stream()
                .map(version -> new DatasetVersionVO(version.getId(), version.getDatasetId(),
                        names.get(version.getDatasetId()), version.getVersion(),
                        version.getStatus(), version.getAsOf(), version.getRowCount(),
                        version.getCreatedByName(), version.getCreatedAt()))
                .toList();
    }

    public DatasetVersionVO version(Long versionId, Long tenantId) {
        if (versionId == null || tenantId == null) {
            throw new IllegalArgumentException("dataset version and tenant are required");
        }
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, versionId)
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        Dataset dataset = datasetMapper.selectById(version.getDatasetId());
        String datasetName = dataset != null && tenantId.equals(dataset.getTenantId())
                ? dataset.getName() : null;
        return new DatasetVersionVO(version.getId(), version.getDatasetId(),
                datasetName, version.getVersion(), version.getStatus(),
                version.getAsOf(), version.getRowCount(),
                version.getCreatedByName(), version.getCreatedAt());
    }

    @Transactional
    public DatasetVersionVO publish(Long versionId, Long tenantId) {
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, versionId)
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        version.setStatus(STATUS_PUBLISHED);
        version.setUpdatedAt(LocalDateTime.now());
        datasetVersionMapper.updateById(version);
        Dataset dataset = datasetMapper.selectById(version.getDatasetId());
        if (dataset != null && tenantId.equals(dataset.getTenantId())) {
            dataset.setStatus(DATASET_STATUS_ACTIVE);
            dataset.setUpdatedAt(LocalDateTime.now());
            datasetMapper.updateById(dataset);
        }
        return new DatasetVersionVO(version.getId(), version.getDatasetId(),
                dataset == null ? null : dataset.getName(), version.getVersion(),
                version.getStatus(), version.getAsOf(), version.getRowCount(),
                version.getCreatedByName(), version.getCreatedAt());
    }

    /** Latest published version, falling back to the newest version of any status. */
    public DatasetVersion defaultVersion(Long tenantId) {
        DatasetVersion published = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getStatus, STATUS_PUBLISHED)
                        .eq(DatasetVersion::getDeleteFlag, false)
                        .orderByDesc(DatasetVersion::getId)
                        .last("LIMIT 1"));
        return published == null ? latest(tenantId) : published;
    }

    public DatasetVersion latest(Long tenantId) {
        return datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false)
                .orderByDesc(DatasetVersion::getId)
                .last("LIMIT 1"));
    }

    private Map<Long, List<DatasetVersion>> versionsByDataset(Long tenantId) {
        Map<Long, List<DatasetVersion>> grouped = new HashMap<>();
        for (DatasetVersion version : datasetVersionMapper.selectList(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false))) {
            grouped.computeIfAbsent(version.getDatasetId(), key -> new java.util.ArrayList<>())
                    .add(version);
        }
        return grouped;
    }
}

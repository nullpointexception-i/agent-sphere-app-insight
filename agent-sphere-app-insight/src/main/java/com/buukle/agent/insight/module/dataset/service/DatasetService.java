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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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

    private final MonthlyReleaseService monthly;

    public DatasetService(DatasetMapper datasetMapper, DatasetVersionMapper datasetVersionMapper,
                          MonthlyReleaseService monthly) {
        this.datasetMapper = datasetMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.monthly = monthly;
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

    /** An explicit release supersedes every standalone choice for that month, never another month. */
    public DatasetPeriodsVO periods(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        List<DatasetVersion> versions = datasetVersionMapper.selectList(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getStatus, STATUS_PUBLISHED)
                        .eq(DatasetVersion::getDeleteFlag, false));
        Map<String, List<DatasetVersion>> months = new HashMap<>();
        for (DatasetVersion version : versions) {
            if (version.getAsOf() == null) continue;
            String period = YearMonth.from(version.getAsOf()).toString();
            months.computeIfAbsent(period, ignored -> new ArrayList<>()).add(version);
        }
        List<DatasetPeriodVO> items = months.entrySet().stream()
                .map(entry -> month(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(DatasetPeriodVO::period).reversed()).toList();
        List<String> periods = items.stream().map(DatasetPeriodVO::period).toList();
        return new DatasetPeriodsVO(periods, periods.isEmpty() ? null : periods.getFirst(), items);
    }

    private DatasetPeriodVO month(String period, List<DatasetVersion> versions) {
        // Follow the explicit chain, not upload order. Legacy choices remain available for manual selection.
        var predecessors = new java.util.HashSet<Long>();
        for (var item : versions) {
            if (item.getMonthlyBase() != null) predecessors.add(item.getMonthlyBase());
        }
        var choices = versions.stream().filter(item -> predecessors.isEmpty()
                        || item.getMonthlyBase() != null && !predecessors.contains(item.getId()))
                .map(item -> new DatasetPeriodVO.PublishedVersion(item.getId(), item.getVersion(),
                        item.getAsOf(), item.getRowCount())).toList();
        if (choices.size() != 1) {
            return new DatasetPeriodVO(period, null, null, null, null, choices.size(), choices);
        }
        var selected = choices.getFirst();
        return new DatasetPeriodVO(period, selected.asOf(), selected.id(), selected.version(),
                selected.rowCount(), choices.size(), choices);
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
        if (versions.isEmpty()) {
            return List.of();
        }
        Map<Long, Dataset> datasets = new HashMap<>();
        for (Dataset dataset : datasetMapper.selectList(Wrappers.<Dataset>lambdaQuery()
                .eq(Dataset::getTenantId, tenantId).eq(Dataset::getDeleteFlag, false)
                .in(Dataset::getId, versions.stream().map(DatasetVersion::getDatasetId).distinct().toList()))) {
            datasets.put(dataset.getId(), dataset);
        }
        return versions.stream().map(v -> describe(v, datasets.get(v.getDatasetId()))).toList();
    }

    private DatasetVersionVO describe(DatasetVersion version, Dataset dataset) {
        return new DatasetVersionVO(version.getId(), version.getDatasetId(), dataset == null ? null : dataset.getName(),
                version.getVersion(), version.getStatus(), version.getAsOf(), version.getRowCount(),
                version.getCreatedByName(), version.getCreatedAt(), dataset == null ? null : dataset.getEntity(),
                version.getMonthlyBase() == null ? List.of() : monthly.snapshot(version).sources());
    }

    public DatasetVersionVO currentRelease(Long tenantId, String period) {
        var version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId).eq(DatasetVersion::getStatus, STATUS_PUBLISHED)
                .eq(DatasetVersion::getDeleteFlag, false).isNotNull(DatasetVersion::getMonthlyBase)
                .eq(StringUtils.hasText(period), DatasetVersion::getAsOf,
                        StringUtils.hasText(period) ? MonthlyReleaseService.date(period) : null)
                .orderByDesc(DatasetVersion::getAsOf, DatasetVersion::getId).last("LIMIT 1"));
        return version == null ? null : describe(version, null);
    }

    public Map<Long, String> versionLabels(Collection<Long> ids, Long tenantId) {
        List<Long> distinct = ids.stream().filter(id -> id != null).distinct().toList();
        if (distinct.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> labels = new HashMap<>();
        for (DatasetVersion version : datasetVersionMapper.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false)
                .in(DatasetVersion::getId, distinct))) {
            labels.put(version.getId(), version.getVersion());
        }
        return labels;
    }

    /** A component of a release is not itself a monthly result identity. Historical releases stay addressable. */
    public void requireReleaseIdentity(Long tenantId, DatasetVersionVO version) {
        if (version.sources().isEmpty() && version.tableType() != null
                && MonthlyReleaseService.TABLES.contains(version.tableType())
                && currentRelease(tenantId, version.businessMonth()) != null) {
            throw new IllegalArgumentException("select the published monthly release, not a source table");
        }
    }

    public static void requirePublishedMonth(DatasetVersionVO version, String period) {
        if (!STATUS_PUBLISHED.equals(version.status())) {
            throw new IllegalArgumentException("dataset version is not published");
        }
        if (version.businessMonth() == null || (StringUtils.hasText(period)
                && !version.businessMonth().equals(period.trim()))) {
            throw new IllegalArgumentException("period conflicts with dataset asOf");
        }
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
        return describe(version, dataset != null && tenantId.equals(dataset.getTenantId()) ? dataset : null);
    }

    public boolean containsBusinessTable(Collection<Long> ids, Long tenantId) {
        return datasetVersionMapper.containsBusinessTable(ids, tenantId);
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
        Dataset dataset = datasetMapper.selectById(version.getDatasetId());
        if (dataset == null || !tenantId.equals(dataset.getTenantId()) || Boolean.TRUE.equals(dataset.getDeleteFlag())) {
            throw new IllegalArgumentException("dataset not found");
        }
        if (STATUS_PUBLISHED.equals(version.getStatus())) return describe(version, dataset);
        monthly.prepareSingle(version, dataset.getEntity());
        version.setStatus(STATUS_PUBLISHED);
        version.setUpdatedAt(LocalDateTime.now());
        datasetVersionMapper.updateById(version);
        dataset.setStatus(DATASET_STATUS_ACTIVE);
        dataset.setUpdatedAt(LocalDateTime.now());
        datasetMapper.updateById(dataset);
        return describe(version, dataset);
    }

    /** Defaults follow the same published business-month choice as the period selector. */
    public DatasetVersion defaultVersion(Long tenantId) {
        var months = periods(tenantId).items();
        if (months.isEmpty() || months.getFirst().datasetVersionId() == null) return null;
        return datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId).eq(DatasetVersion::getStatus, STATUS_PUBLISHED)
                .eq(DatasetVersion::getDeleteFlag, false)
                .eq(DatasetVersion::getId, months.getFirst().datasetVersionId()));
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

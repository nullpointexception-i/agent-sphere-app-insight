package com.buukle.agent.insight.module.dataset.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO.Review;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.MonthlySourceMapper;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.metric.service.MetricGoalSyncService;
import com.buukle.agent.insight.pack.PackDataNature;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An append-only monthly release chain for the operations ledger.
 *
 * <p>Reuses the dataset-version monthly release model (monthlyBase / monthlySources) but
 * selects candidates generically from the ledger pack's object types rather than the fixed
 * demo table set. Publishing marks the chosen table versions published, freezes them into a
 * monthly release and synchronizes formal goals from the landed monthly-goal table.</p>
 */
@Service
public class LedgerReleaseService {

    private static final String MONTHLY = "monthly";
    private static final String OBJECT_TYPE = "DATASET_VERSION";
    private static final long FIRST = 0L;

    private final DatasetMapper datasets;
    private final DatasetVersionMapper versions;
    private final MonthlySourceMapper monthlySourceMapper;
    private final AuditService audit;
    private final ObjectMapper json;
    private final PackRegistry packRegistry;
    private final MetricGoalSyncService goalSync;
    private final JobService jobService;

    public LedgerReleaseService(DatasetMapper datasets, DatasetVersionMapper versions,
                                MonthlySourceMapper monthlySourceMapper, AuditService audit,
                                ObjectMapper json, PackRegistry packRegistry, MetricGoalSyncService goalSync,
                                JobService jobService) {
        this.datasets = datasets;
        this.versions = versions;
        this.monthlySourceMapper = monthlySourceMapper;
        this.audit = audit;
        this.json = json;
        this.packRegistry = packRegistry;
        this.goalSync = goalSync;
        this.jobService = jobService;
    }

    @Transactional(readOnly = true)
    public Review review(Long tenantId, String period) {
        List<String> objectTypes = objectTypes();
        List<String> periods = availablePeriods(tenantId, objectTypes);
        if (period == null && periods.isEmpty()) {
            return new Review(null, periods, List.of(), null, List.of());
        }
        String effective = period == null ? periods.getFirst() : period;
        LocalDate date = monthStart(effective);
        List<DatasetVersion> history = history(tenantId, date);
        LedgerReleaseVO current = history.isEmpty() ? null : snapshot(history.getFirst());
        List<Source> candidates = candidates(tenantId, objectTypes, date);
        return new Review(effective, periods, candidates, current,
                history.stream().map(DatasetVersion::getId).toList());
    }

    @Transactional
    public LedgerReleaseVO publish(Long tenantId, String period, Long userId, String username) {
        if (tenantId == null || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant and business month are required");
        }
        LocalDate date = monthStart(period);
        monthlySourceMapper.lockMonth(tenantId, date);
        List<Source> chosen = candidates(tenantId, objectTypes(), date);
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("no released ledger table for " + period);
        }
        List<DatasetVersion> history = history(tenantId, date);
        long base = history.isEmpty() ? FIRST : history.getFirst().getId();
        for (Source source : chosen) {
            DatasetVersion version = versions.selectById(source.datasetVersionId());
            if (version == null) {
                continue;
            }
            if (!DatasetService.STATUS_PUBLISHED.equals(version.getStatus())) {
                version.setStatus(DatasetService.STATUS_PUBLISHED);
                versions.updateById(version);
            }
            // Superseded table versions of the same month must not stay PUBLISHED:
            // sheet-name aggregates would otherwise double count re-imported rows.
            // Imports create a fresh dataset row per sheet, so demote across datasets
            // of the same entity, not only within the chosen version's dataset.
            String entity = datasets.selectById(version.getDatasetId()).getEntity();
            versions.update(null, Wrappers.<DatasetVersion>update()
                    .eq("tenant_id", tenantId)
                    .eq("as_of", version.getAsOf())
                    .eq("status", DatasetService.STATUS_PUBLISHED)
                    .ne("id", version.getId())
                    .apply("dataset_id IN (SELECT id FROM insight_dataset WHERE tenant_id = {0}"
                            + " AND entity = {1} AND NOT delete_flag)", tenantId, entity)
                    .set("status", DatasetImportService.STATUS_RELEASED));
        }
        publishArchives(tenantId);
        DatasetVersion release = createRelease(tenantId, userId, username, date, base, chosen,
                history.size() + 1);
        audit.record(tenantId, userId, username, AuditActions.DATASET_PUBLISH, OBJECT_TYPE,
                String.valueOf(release.getId()), Map.of("sources", chosen.size(), "baseVersionId", base));
        goalSync.sync(tenantId, period, userId, username);
        jobService.enqueueMetricCompute(period, release.getId(), tenantId, userId, username);
        return snapshot(release);
    }

    /** Archive tables (no business month) are published once so cross-month joins can read them. */
    private void publishArchives(Long tenantId) {
        List<Dataset> ledger = ledgerDatasets(tenantId, objectTypes());
        if (ledger.isEmpty()) {
            return;
        }
        List<Long> ids = ledger.stream().map(Dataset::getId).toList();
        List<DatasetVersion> archives = versions.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId).in(DatasetVersion::getDatasetId, ids)
                .isNull(DatasetVersion::getAsOf)
                .eq(DatasetVersion::getStatus, DatasetImportService.STATUS_RELEASED)
                .eq(DatasetVersion::getDeleteFlag, false));
        Map<Long, DatasetVersion> latestByDataset = new LinkedHashMap<>();
        for (DatasetVersion archive : archives) {
            DatasetVersion prior = latestByDataset.get(archive.getDatasetId());
            if (prior == null || archive.getId() > prior.getId()) {
                latestByDataset.put(archive.getDatasetId(), archive);
            }
        }
        for (DatasetVersion archive : latestByDataset.values()) {
            archive.setStatus(DatasetService.STATUS_PUBLISHED);
            versions.updateById(archive);
            String archiveEntity = datasets.selectById(archive.getDatasetId()).getEntity();
            versions.update(null, Wrappers.<DatasetVersion>update()
                    .eq("tenant_id", tenantId)
                    .isNull("as_of")
                    .eq("status", DatasetService.STATUS_PUBLISHED)
                    .ne("id", archive.getId())
                    .apply("dataset_id IN (SELECT id FROM insight_dataset WHERE tenant_id = {0}"
                            + " AND entity = {1} AND NOT delete_flag)", tenantId, archiveEntity)
                    .set("status", DatasetImportService.STATUS_RELEASED));
        }
    }

    public LedgerReleaseVO get(Long tenantId, Long id) {
        DatasetVersion version = versions.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, id).eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getStatus, DatasetService.STATUS_PUBLISHED)
                .isNotNull(DatasetVersion::getMonthlyBase).eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("ledger release not found");
        }
        return snapshot(version);
    }

    private List<String> objectTypes() {
        PackManifest manifest = packRegistry.require(com.buukle.agent.insight.module.datasource.service
                .LedgerWorkbookImportService.LEDGER_PACK);
        return manifest.datasets().stream().map(PackManifest.DatasetBinding::objectType).distinct().toList();
    }

    private Map<String, String> natureByObjectType() {
        PackManifest manifest = packRegistry.require(com.buukle.agent.insight.module.datasource.service
                .LedgerWorkbookImportService.LEDGER_PACK);
        Map<String, String> natures = new LinkedHashMap<>();
        for (PackManifest.DatasetBinding binding : manifest.datasets()) {
            natures.put(binding.objectType(), binding.natureOrDefault().name());
        }
        return natures;
    }

    private List<Dataset> ledgerDatasets(Long tenantId, List<String> objectTypes) {
        if (objectTypes.isEmpty()) {
            return List.of();
        }
        return datasets.selectList(Wrappers.<Dataset>lambdaQuery()
                .eq(Dataset::getTenantId, tenantId).in(Dataset::getEntity, objectTypes)
                .eq(Dataset::getDeleteFlag, false));
    }

    private List<String> availablePeriods(Long tenantId, List<String> objectTypes) {
        List<Dataset> ledger = ledgerDatasets(tenantId, objectTypes);
        if (ledger.isEmpty()) {
            return List.of();
        }
        List<Long> ids = ledger.stream().map(Dataset::getId).toList();
        return versions.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getTenantId, tenantId).in(DatasetVersion::getDatasetId, ids)
                        .isNotNull(DatasetVersion::getAsOf).eq(DatasetVersion::getDeleteFlag, false)
                        .in(DatasetVersion::getStatus, DatasetImportService.STATUS_RELEASED,
                                DatasetService.STATUS_PUBLISHED))
                .stream().map(version -> YearMonth.from(version.getAsOf()).toString())
                .distinct().sorted(Comparator.reverseOrder()).toList();
    }

    private List<Source> candidates(Long tenantId, List<String> objectTypes, LocalDate date) {
        List<Dataset> ledger = ledgerDatasets(tenantId, objectTypes);
        if (ledger.isEmpty()) {
            return List.of();
        }
        Map<Long, String> entityByDataset = new LinkedHashMap<>();
        for (Dataset dataset : ledger) {
            entityByDataset.put(dataset.getId(), dataset.getEntity());
        }
        List<DatasetVersion> released = versions.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId)
                .in(DatasetVersion::getDatasetId, entityByDataset.keySet())
                .eq(DatasetVersion::getAsOf, date)
                .in(DatasetVersion::getStatus, DatasetImportService.STATUS_RELEASED,
                        DatasetService.STATUS_PUBLISHED)
                .gt(DatasetVersion::getRowCount, 0).eq(DatasetVersion::getDeleteFlag, false));
        Map<String, DatasetVersion> latest = new LinkedHashMap<>();
        for (DatasetVersion version : released) {
            String entity = entityByDataset.get(version.getDatasetId());
            DatasetVersion prior = latest.get(entity);
            if (prior == null || version.getId() > prior.getId()) {
                latest.put(entity, version);
            }
        }
        Map<String, String> natures = natureByObjectType();
        List<Source> sources = new ArrayList<>();
        latest.forEach((entity, version) -> sources.add(new Source(entity, version.getId(),
                version.getVersion(), version.getRowCount() == null ? 0 : version.getRowCount(),
                natures.getOrDefault(entity, PackDataNature.BUSINESS.name()))));
        sources.sort(Comparator.comparing(Source::objectType));
        return sources;
    }

    private DatasetVersion createRelease(Long tenantId, Long userId, String username, LocalDate date,
                                         long base, List<Source> chosen, int sequence) {
        Dataset dataset = new Dataset();
        dataset.setTenantId(tenantId);
        dataset.setEntity(MONTHLY);
        dataset.setGrain(MONTHLY);
        dataset.setName(YearMonth.from(date).toString());
        dataset.setStatus(DatasetService.DATASET_STATUS_ACTIVE);
        dataset.setCreatedBy(userId);
        dataset.setCreatedByName(username);
        datasets.insert(dataset);
        DatasetVersion version = new DatasetVersion();
        version.setTenantId(tenantId);
        version.setDatasetId(dataset.getId());
        version.setAsOf(date);
        version.setStatus(DatasetService.STATUS_PUBLISHED);
        version.setVersion(YearMonth.from(date) + "-v" + sequence);
        version.setRowCount(chosen.stream().mapToLong(Source::rowCount).sum());
        version.setCreatedBy(userId);
        version.setCreatedByName(username);
        version.setMonthlyBase(base);
        version.setMonthlySources(encode(chosen));
        versions.insert(version);
        return version;
    }

    private List<DatasetVersion> history(Long tenantId, LocalDate date) {
        return versions.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId).eq(DatasetVersion::getAsOf, date)
                .isNotNull(DatasetVersion::getMonthlyBase).eq(DatasetVersion::getDeleteFlag, false)
                .eq(DatasetVersion::getStatus, DatasetService.STATUS_PUBLISHED)
                .orderByDesc(DatasetVersion::getId));
    }

    private LedgerReleaseVO snapshot(DatasetVersion version) {
        try {
            List<Source> sources = json.readValue(version.getMonthlySources(), new TypeReference<>() {});
            return new LedgerReleaseVO(version.getId(), version.getVersion(),
                    YearMonth.from(version.getAsOf()).toString(), version.getMonthlyBase(), sources);
        } catch (Exception e) {
            throw new IllegalStateException("unreadable ledger release", e);
        }
    }

    private String encode(List<Source> sources) {
        try {
            return json.writeValueAsString(sources);
        } catch (Exception e) {
            throw new IllegalStateException("cannot save ledger release", e);
        }
    }

    private static LocalDate monthStart(String period) {
        try {
            return YearMonth.parse(period).atDay(1);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid business month");
        }
    }

    /** Frozen table versions of one released month, keyed by object type. */
    public Map<String, Long> monthSources(Long tenantId, String period) {
        Review review = review(tenantId, period);
        Map<String, Long> sources = new LinkedHashMap<>();
        if (review.current() != null) {
            for (Source source : review.current().sources()) {
                sources.put(source.objectType(), source.datasetVersionId());
            }
        }
        return sources;
    }

    /** Published non-periodic archive versions, keyed by object type. */
    public Map<String, Long> archiveSources(Long tenantId) {
        List<Dataset> ledger = ledgerDatasets(tenantId, objectTypes());
        Map<String, Long> sources = new LinkedHashMap<>();
        if (ledger.isEmpty()) {
            return sources;
        }
        Map<Long, String> entityByDataset = new LinkedHashMap<>();
        for (Dataset dataset : ledger) {
            entityByDataset.put(dataset.getId(), dataset.getEntity());
        }
        List<DatasetVersion> archives = versions.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId)
                .in(DatasetVersion::getDatasetId, entityByDataset.keySet())
                .isNull(DatasetVersion::getAsOf)
                .eq(DatasetVersion::getStatus, DatasetService.STATUS_PUBLISHED)
                .eq(DatasetVersion::getDeleteFlag, false));
        for (DatasetVersion archive : archives) {
            String entity = entityByDataset.get(archive.getDatasetId());
            Long prior = sources.get(entity);
            if (prior == null || archive.getId() > prior) {
                sources.put(entity, archive.getId());
            }
        }
        return sources;
    }}

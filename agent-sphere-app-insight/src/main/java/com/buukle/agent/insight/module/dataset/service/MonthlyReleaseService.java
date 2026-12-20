package com.buukle.agent.insight.module.dataset.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseDTO;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Review;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.MonthlySourceMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** An append-only release chain per tenant and month, independent of upload order and size. */
@Service
@RequiredArgsConstructor
public class MonthlyReleaseService {
    public static final String MONTHLY = "monthly";
    public static final String SALES = "sales";
    public static final String COST = "cost";
    public static final String EXPENSE = "expense";
    public static final String AFTER_SALES = "after_sales";
    public static final String INVENTORY = "inventory";
    public static final String PICKING = "picking";
    public static final String BUDGET = "budget";
    public static final List<String> TABLES = List.of(SALES, COST, EXPENSE, AFTER_SALES, INVENTORY, PICKING, BUDGET);
    private static final long FIRST = 0L;
    private static final String OBJECT_TYPE = "DATASET_VERSION";
    private final DatasetMapper datasets;
    private final DatasetVersionMapper versions;
    private final MonthlySourceMapper sources;
    private final AuditService audit;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public Review review(Long tenant, String period) {
        var periods = sources.dates(tenant).stream().map(d -> YearMonth.from(d).toString()).distinct().toList();
        if (period == null && periods.isEmpty()) return new Review(null, periods, TABLES, null, List.of(), List.of());
        LocalDate date = date(period == null ? periods.getFirst() : period);
        var releases = history(tenant, date);
        var current = releases.isEmpty() ? null : snapshot(releases.getFirst());
        var candidates = compare(sources.candidates(tenant, date), current);
        return new Review(YearMonth.from(date).toString(), periods, TABLES, current, candidates,
                releases.stream().map(DatasetVersion::getId).toList());
    }

    public MonthlyReleaseVO get(Long tenant, Long id) {
        var version = versions.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, id).eq(DatasetVersion::getTenantId, tenant)
                .eq(DatasetVersion::getStatus, DatasetService.STATUS_PUBLISHED)
                .isNotNull(DatasetVersion::getMonthlyBase).eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) throw new IllegalArgumentException("monthly release not found");
        return snapshot(version);
    }

    /** The existing per-month sales confirmation keeps its public id as the initial singleton release. */
    void prepareSingle(DatasetVersion version, String tableType) {
        if (tableType == null || !TABLES.contains(tableType)) return;
        Long tenant = version.getTenantId();
        LocalDate date = version.getAsOf();
        if (date == null || !SALES.equals(tableType)) {
            throw new IllegalArgumentException("review and confirm monthly sources");
        }
        sources.lockMonth(tenant, date);
        var locked = versions.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenant).eq(DatasetVersion::getId, version.getId())
                .eq(DatasetVersion::getAsOf, date).eq(DatasetVersion::getDeleteFlag, false).last("FOR UPDATE"));
        if (locked == null || !DatasetImportService.STATUS_RELEASED.equals(locked.getStatus())) {
            throw new IllegalArgumentException("review a released candidate before confirmation");
        }
        if (!history(tenant, date).isEmpty()) {
            throw new IllegalArgumentException("review changes and explicitly choose sources for this month");
        }
        var candidate = sources.candidates(tenant, date).stream()
                .filter(source -> source.id().equals(version.getId())).findFirst();
        if (candidate.isPresent()) {
            version.setMonthlyBase(FIRST);
            version.setMonthlySources(encode(List.of(candidate.get())));
        } else if (!sources.legacySales(tenant, version.getId())) {
            throw new IllegalArgumentException("sales review did not pass");
        }
    }

    @Transactional
    public MonthlyReleaseVO confirm(Long tenant, Long user, String username, MonthlyReleaseDTO request) {
        LocalDate date = date(request.period());
        if (request.baseVersionId() == null || request.ids() == null || request.carryIds() == null) {
            throw new IllegalArgumentException("review the current release and its complete selection");
        }
        var ids = new ArrayList<>(request.ids());
        ids.addAll(request.carryIds());
        if (ids.isEmpty() || ids.size() > TABLES.size() || ids.stream().anyMatch(Objects::isNull)
                || new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("select distinct versions");
        }
        sources.lockMonth(tenant, date);
        var releases = history(tenant, date);
        var current = releases.isEmpty() ? null : snapshot(releases.getFirst());
        if (current != null && current.baseVersionId().equals(request.baseVersionId())
                && sameSelection(current, request)) return current;
        long base = current == null ? FIRST : current.datasetVersionId();
        if (base != request.baseVersionId()) throw new IllegalArgumentException("monthly release has changed");
        var locked = versions.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenant).eq(DatasetVersion::getAsOf, date)
                .eq(DatasetVersion::getDeleteFlag, false).in(DatasetVersion::getId, ids)
                .orderByAsc(DatasetVersion::getId).last("FOR UPDATE"));
        var chosen = select(compare(sources.candidates(tenant, date), current), ids, request.carryIds());
        if (current != null && chosen.stream().allMatch(Source::carried) && chosen.size() == current.sources().size()) {
            return current;
        }
        for (var source : locked) {
            if (!DatasetService.STATUS_PUBLISHED.equals(source.getStatus())) {
                source.setStatus(DatasetService.STATUS_PUBLISHED);
                versions.updateById(source);
            }
        }
        var release = create(tenant, user, username, date, base, chosen, releases.size() + 1);
        audit.record(tenant, user, username, AuditActions.DATASET_PUBLISH, OBJECT_TYPE,
                String.valueOf(release.getId()), Map.of("sources", ids, "baseVersionId", base));
        return snapshot(release);
    }

    private static boolean sameSelection(MonthlyReleaseVO release, MonthlyReleaseDTO request) {
        return release.sources().size() == request.ids().size() + request.carryIds().size()
                && release.sources().stream().allMatch(source ->
                (source.carried() ? request.carryIds() : request.ids()).contains(source.id()));
    }

    private static List<Source> select(List<Source> candidates, List<Long> ids, List<Long> carry) {
        var selected = candidates.stream().filter(source -> ids.contains(source.id())).toList();
        Set<String> types = new HashSet<>();
        if (selected.size() != ids.size() || selected.stream().anyMatch(source ->
                !types.add(source.tableType()) || source.carried() != carry.contains(source.id()))) {
            throw new IllegalArgumentException("invalid, conflicting or unconfirmed monthly selection");
        }
        return selected;
    }

    private static List<Source> compare(List<Source> candidates, MonthlyReleaseVO current) {
        if (current == null) return candidates;
        return candidates.stream().map(item -> item.comparedWith(current.sources().stream()
                .filter(prior -> prior.tableType().equals(item.tableType())).findFirst().orElse(null))).toList();
    }

    private DatasetVersion create(Long tenant, Long user, String username, LocalDate date, long base,
                                  List<Source> chosen, int sequence) {
        Dataset dataset = new Dataset();
        dataset.setTenantId(tenant);
        dataset.setEntity(MONTHLY);
        dataset.setGrain(MONTHLY);
        dataset.setName(YearMonth.from(date).toString());
        dataset.setStatus(DatasetService.DATASET_STATUS_ACTIVE);
        dataset.setCreatedBy(user);
        dataset.setCreatedByName(username);
        datasets.insert(dataset);
        DatasetVersion version = new DatasetVersion();
        version.setTenantId(tenant);
        version.setDatasetId(dataset.getId());
        version.setAsOf(date);
        version.setStatus(DatasetService.STATUS_PUBLISHED);
        version.setVersion(YearMonth.from(date) + "-v" + sequence);
        version.setRowCount(chosen.stream().mapToLong(Source::rowCount).sum());
        version.setCreatedBy(user);
        version.setCreatedByName(username);
        version.setMonthlyBase(base);
        version.setMonthlySources(encode(chosen));
        versions.insert(version);
        return version;
    }

    private List<DatasetVersion> history(Long tenant, LocalDate date) {
        return versions.selectList(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenant).eq(DatasetVersion::getAsOf, date)
                .isNotNull(DatasetVersion::getMonthlyBase).eq(DatasetVersion::getDeleteFlag, false)
                .eq(DatasetVersion::getStatus, DatasetService.STATUS_PUBLISHED)
                .orderByDesc(DatasetVersion::getId));
    }

    MonthlyReleaseVO snapshot(DatasetVersion version) {
        try {
            List<Source> items = json.readValue(version.getMonthlySources(), new TypeReference<>() {});
            List<String> missing = TABLES.stream().filter(type -> items.stream()
                    .noneMatch(item -> type.equals(item.tableType()))).toList();
            return new MonthlyReleaseVO(version.getId(), version.getVersion(), YearMonth.from(version.getAsOf()).toString(),
                    version.getMonthlyBase(), items, missing);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("unreadable monthly release", ex);
        }
    }

    private String encode(List<Source> items) {
        try {
            return json.writeValueAsString(items);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("cannot save monthly release", ex);
        }
    }

    static LocalDate date(String period) {
        try {
            if (period == null) throw new IllegalArgumentException("business month is required");
            return YearMonth.parse(period).atDay(1);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("invalid business month");
        }
    }
}

package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.metric.dto.LedgerLibraryItem;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The full operations-ledger metric library with filters, target status and favorites. */
@Service
public class LedgerLibraryService {

    private static final String MET = "MET";
    private static final String UNMET = "UNMET";
    private static final String PENDING = "PENDING";
    private static final String UNSET = "UNSET";
    private static final String CONFLICT = "CONFLICT";
    private static final String DOWN = "D";
    private static final String UPPER = "UPPER";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final MetricResultMapper results;
    private final LedgerReleaseService releases;
    private final MetricDefinitionService definitions;
    private final MetricGoalService goals;
    private final MetricFavoriteService favorites;

    public LedgerLibraryService(MetricResultMapper results, LedgerReleaseService releases,
                                MetricDefinitionService definitions, MetricGoalService goals,
                                MetricFavoriteService favorites) {
        this.results = results;
        this.releases = releases;
        this.definitions = definitions;
        this.goals = goals;
        this.favorites = favorites;
    }

    @Transactional(readOnly = true)
    public List<LedgerLibraryItem> library(Long tenantId, Long userId, String period,
                                           String query, String department, String category,
                                           String favoriteMode) {
        if (tenantId == null || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant and business month are required");
        }
        String pack = LedgerWorkbookImportService.LEDGER_PACK;
        Map<String, MetricResult> current = resultsFor(tenantId, pack, period);
        Map<String, MetricResult> prior = resultsFor(tenantId, pack,
                YearMonth.parse(period).minusMonths(1).toString());
        Set<String> favs = new HashSet<>(favorites.list(tenantId, userId));
        String q = query == null ? "" : query.trim().toLowerCase();
        List<LedgerLibraryItem> out = new ArrayList<>();
        for (MetricDefinition definition : definitions.definitions(tenantId, pack)) {
            String[] tags = tags(definition);
            String cat = tags.length > 0 ? tags[0] : "";
            String dir = tags.length > 1 ? tags[1] : "";
            if (StringUtils.hasText(department) && !department.equals(definition.getDepartment())) {
                continue;
            }
            if (StringUtils.hasText(category) && !category.equals(cat)) {
                continue;
            }
            if (!q.isEmpty() && !matches(definition, q)) {
                continue;
            }
            MetricResult cur = current.get(definition.getMetricCode());
            MetricResult prev = prior.get(definition.getMetricCode());
            BigDecimal value = cur == null ? null : cur.getValue();
            boolean favorite = favs.contains(definition.getMetricCode());
            if ("favorite".equals(favoriteMode) && !favorite) {
                continue;
            }
            List<MetricGoalVO> approved = goals.approved(tenantId, definition.getMetricCode(), period);
            BigDecimal target = approved.isEmpty() ? null : approved.getFirst().targetValue();
            String targetDirection = dir;
            if (!approved.isEmpty() && StringUtils.hasText(approved.getFirst().direction())) {
                targetDirection = UPPER.equals(approved.getFirst().direction()) ? DOWN : "U";
            }
            String targetStatus = targetStatus(value, target, targetDirection, approved);
            if ("belowGoal".equals(favoriteMode) && !UNMET.equals(targetStatus)) {
                continue;
            }
            BigDecimal attainment = value != null && target != null && target.compareTo(BigDecimal.ZERO) > 0
                    ? value.divide(target, 6, RoundingMode.HALF_UP) : null;
            out.add(new LedgerLibraryItem(definition.getMetricCode(), definition.getName(), cat,
                    definition.getDepartment(), definition.getDefinition(), value, definition.getUnit(),
                    cur == null ? "NOT_EXECUTED" : cur.getStatus(),
                    prev == null ? null : prev.getValue(), targetDirection, target, targetStatus,
                    attainment, favorite));
        }
        return out;
    }

    private static String targetStatus(BigDecimal value, BigDecimal target, String direction,
                                       List<MetricGoalVO> approved) {
        if (value == null) {
            return PENDING;
        }
        if (target == null) {
            return UNSET;
        }
        boolean conflict = approved.stream().map(MetricGoalVO::targetValue)
                .filter(java.util.Objects::nonNull).distinct().count() > 1;
        if (conflict) {
            return CONFLICT;
        }
        int cmp = value.compareTo(target);
        boolean met = DOWN.equals(direction) ? cmp <= 0 : cmp >= 0;
        return met ? MET : UNMET;
    }

    private static boolean matches(MetricDefinition definition, String q) {
        return contains(definition.getName(), q) || contains(definition.getMetricCode(), q)
                || contains(definition.getDefinition(), q);
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase().contains(q);
    }

    private Map<String, MetricResult> resultsFor(Long tenantId, String pack, String period) {
        LedgerReleaseVO release = releases.review(tenantId, period).current();
        Map<String, MetricResult> map = new HashMap<>();
        if (release == null) {
            return map;
        }
        List<MetricResult> list = results.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId).eq(MetricResult::getPackCode, pack)
                .eq(MetricResult::getDatasetVersionId, release.datasetVersionId())
                .eq(MetricResult::getPeriod, period).eq(MetricResult::getScopeType, "ALL")
                .isNull(MetricResult::getScopeKey).eq(MetricResult::getDeleteFlag, false)
                .orderByDesc(MetricResult::getId));
        for (MetricResult result : list) {
            map.putIfAbsent(result.getMetricCode(), result);
        }
        return map;
    }

    private static String[] tags(MetricDefinition definition) {
        if (!StringUtils.hasText(definition.getTags())) {
            return new String[0];
        }
        try {
            List<String> list = JSON.readValue(definition.getTags(), new TypeReference<>() {});
            return list.toArray(new String[0]);
        } catch (Exception e) {
            return new String[0];
        }
    }
}

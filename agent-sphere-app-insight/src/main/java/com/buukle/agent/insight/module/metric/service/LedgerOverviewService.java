package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.metric.dto.LedgerOverviewVO;
import com.buukle.agent.insight.module.metric.dto.LedgerOverviewVO.Card;
import com.buukle.agent.insight.module.metric.dto.LedgerSeriesVO;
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
import java.util.List;
import java.util.Map;

/** Builds the operations-ledger overview cards from frozen metric snapshots. */
@Service
public class LedgerOverviewService {

    private static final List<String> CORE = List.of("REV", "OP", "PAID", "AR_OVERDUE", "DUE_LINE_OTIF");
    private static final List<String> RATIOS = List.of("OP_RATE", "COLLECTION_RATIO", "OVERDUE_RATE", "ledger-9");
    private static final String OVERDUE = "AR_OVERDUE";
    private static final String PAID = "PAID";
    private static final int RECENT_MONTHS = 6;
    private static final BigDecimal HIGH_RISK = new BigDecimal("1.5");
    private static final String STATUS_COMPUTED = "COMPUTED";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final MetricResultMapper results;
    private final LedgerReleaseService releases;
    private final MetricGoalService goals;
    private final MetricDefinitionService definitions;

    public LedgerOverviewService(MetricResultMapper results, LedgerReleaseService releases,
                                 MetricGoalService goals, MetricDefinitionService definitions) {
        this.results = results;
        this.releases = releases;
        this.goals = goals;
        this.definitions = definitions;
    }

    @Transactional(readOnly = true)
    public LedgerOverviewVO overview(Long tenantId, String period) {
        if (tenantId == null || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant and business month are required");
        }
        String pack = LedgerWorkbookImportService.LEDGER_PACK;
        Map<String, MetricDefinition> defs = new HashMap<>();
        for (MetricDefinition definition : definitions.definitions(tenantId, pack)) {
            defs.put(definition.getMetricCode(), definition);
        }
        Map<String, MetricResult> current = resultsFor(tenantId, pack, period);
        String priorPeriod = YearMonth.parse(period).minusMonths(1).toString();
        Map<String, MetricResult> prior = resultsFor(tenantId, pack, priorPeriod);
        List<Card> core = new ArrayList<>();
        for (String code : CORE) {
            core.add(card(tenantId, period, code, defs.get(code), current.get(code), prior.get(code)));
        }
        List<Card> ratios = new ArrayList<>();
        for (String code : RATIOS) {
            ratios.add(card(tenantId, period, code, defs.get(code), current.get(code), prior.get(code)));
        }
        return new LedgerOverviewVO(period, core, ratios);
    }

    /** Latest snapshot per released month for one metric, oldest first. */
    @Transactional(readOnly = true)
    public LedgerSeriesVO series(Long tenantId, String code) {
        if (tenantId == null || !StringUtils.hasText(code)) {
            throw new IllegalArgumentException("tenant and metric code are required");
        }
        String pack = LedgerWorkbookImportService.LEDGER_PACK;
        List<MetricResult> list = results.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId).eq(MetricResult::getPackCode, pack)
                .eq(MetricResult::getMetricCode, code).eq(MetricResult::getScopeType, "ALL")
                .isNull(MetricResult::getScopeKey).eq(MetricResult::getDeleteFlag, false)
                .orderByAsc(MetricResult::getPeriod).orderByDesc(MetricResult::getId));
        Map<String, MetricResult> latest = new java.util.LinkedHashMap<>();
        for (MetricResult result : list) {
            latest.putIfAbsent(result.getPeriod(), result);
        }
        List<LedgerSeriesVO.Point> points = new ArrayList<>();
        String unit = null;
        for (MetricResult result : latest.values()) {
            points.add(new LedgerSeriesVO.Point(result.getPeriod(), result.getValue(),
                    result.getStatus(), result.getId()));
            unit = result.getUnit();
        }
        return new LedgerSeriesVO(code, unit, points);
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

    private Card card(Long tenantId, String period, String code, MetricDefinition definition,
                      MetricResult current, MetricResult prior) {
        String name = definition == null ? code : definition.getName();
        String[] tags = tags(definition);
        String category = tags.length > 0 ? tags[0] : "";
        String direction = tags.length > 1 ? tags[1] : "";
        BigDecimal value = current == null ? null : current.getValue();
        String status = current == null ? "NOT_EXECUTED" : current.getStatus();
        String reason = current != null && current.getValue() == null ? current.getStatus() : null;
        BigDecimal priorValue = prior == null ? null : prior.getValue();
        BigDecimal target = null;
        String goalDirection = direction;
        List<MetricGoalVO> approved = goals.approved(tenantId, code, period);
        if (!approved.isEmpty()) {
            target = approved.getFirst().targetValue();
            if (StringUtils.hasText(approved.getFirst().direction())) {
                goalDirection = "UPPER".equals(approved.getFirst().direction()) ? "D" : "U";
            }
        }
        BigDecimal attainment = null;
        boolean highRisk = false;
        if (value != null && target != null && target.compareTo(BigDecimal.ZERO) > 0) {
            attainment = value.divide(target, 6, RoundingMode.HALF_UP);
            if (OVERDUE.equals(code) && attainment.compareTo(HIGH_RISK) >= 0) {
                highRisk = true;
            }
        }
        BigDecimal numerator = current == null ? null : current.getNumerator();
        BigDecimal denominator = current == null ? null : current.getDenominator();
        BigDecimal priorNumerator = prior == null ? null : prior.getNumerator();
        List<BigDecimal> recent = PAID.equals(code) ? recentValues(tenantId, period, code) : null;
        return new Card(code, name, category, value, definition == null ? null : definition.getUnit(),
                status, priorValue, target, goalDirection, attainment, highRisk, reason,
                numerator, denominator, priorNumerator, recent);
    }

    /** Trailing six published values for one metric, oldest first, current month included. */
    private List<BigDecimal> recentValues(Long tenantId, String period, String code) {
        String pack = LedgerWorkbookImportService.LEDGER_PACK;
        List<MetricResult> list = results.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId).eq(MetricResult::getPackCode, pack)
                .eq(MetricResult::getMetricCode, code).eq(MetricResult::getScopeType, "ALL")
                .isNull(MetricResult::getScopeKey).eq(MetricResult::getDeleteFlag, false)
                .le(MetricResult::getPeriod, period)
                .orderByAsc(MetricResult::getPeriod).orderByDesc(MetricResult::getId));
        Map<String, MetricResult> latest = new java.util.LinkedHashMap<>();
        for (MetricResult result : list) {
            latest.putIfAbsent(result.getPeriod(), result);
        }
        List<MetricResult> ordered = new ArrayList<>(latest.values());
        int from = Math.max(0, ordered.size() - RECENT_MONTHS);
        List<BigDecimal> values = new ArrayList<>();
        for (MetricResult result : ordered.subList(from, ordered.size())) {
            values.add(result.getValue());
        }
        return values;
    }

    private static String[] tags(MetricDefinition definition) {
        if (definition == null || !StringUtils.hasText(definition.getTags())) {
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

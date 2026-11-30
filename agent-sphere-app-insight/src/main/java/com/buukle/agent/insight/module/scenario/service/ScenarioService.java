package com.buukle.agent.insight.module.scenario.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.scenario.dto.ScenarioCreateDTO;
import com.buukle.agent.insight.module.scenario.dto.ScenarioResultVO;
import com.buukle.agent.insight.module.scenario.dto.ScenarioVO;
import com.buukle.agent.insight.module.scenario.entity.Scenario;
import com.buukle.agent.insight.module.scenario.mapper.ScenarioMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Computes deterministic what-if scenarios from baseline metrics. */
@Service
public class ScenarioService {

    public static final String STATUS_DRAFT = "DRAFT";
    private static final String METRIC_REVENUE = "REV";
    private static final String METRIC_GROSS_PROFIT = "GM";
    private static final BigDecimal MIN_PCT = BigDecimal.valueOf(-50);
    private static final BigDecimal MAX_PCT = BigDecimal.valueOf(100);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MONEY_SCALE = 2;
    private static final int MARGIN_SCALE = 4;
    private static final int LIST_LIMIT = 100;
    private static final String TYPE_JOINT = "JOINT";
    private static final Set<String> SCENARIO_TYPES =
            Set.of(TYPE_JOINT, "QUOTE", "CUSTOMER", "TARGET_PATH");

    private static String scenarioType(String value) {
        if (value == null || value.isBlank()) {
            return TYPE_JOINT;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return SCENARIO_TYPES.contains(normalized) ? normalized : TYPE_JOINT;
    }

    private final ScenarioMapper scenarioMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final MetricQueryService metricQueryService;
    private final ObjectMapper objectMapper;

    public ScenarioService(ScenarioMapper scenarioMapper,
                           DatasetVersionMapper datasetVersionMapper,
                           MetricQueryService metricQueryService,
                           ObjectMapper objectMapper) {
        this.scenarioMapper = scenarioMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.metricQueryService = metricQueryService;
        this.objectMapper = objectMapper;
    }

    public ScenarioResultVO preview(ScenarioCreateDTO request, Long tenantId) {
        return calculate(request, tenantId);
    }

    @Transactional
    public ScenarioVO save(ScenarioCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.name())) {
            throw new IllegalArgumentException("name is required");
        }
        ScenarioResultVO result = calculate(request, tenantId);
        Scenario scenario = new Scenario();
        scenario.setTenantId(tenantId);
        scenario.setDatasetVersionId(request.datasetVersionId());
        scenario.setName(request.name().trim());
        scenario.setScenarioType(scenarioType(request.scenarioType()));
        scenario.setAssumptions(write(new Assumptions(
                pct(request.priceChangePct()), pct(request.volumeChangePct()),
                pct(request.costChangePct()))));
        scenario.setResult(write(result));
        scenario.setStatus(STATUS_DRAFT);
        scenario.setCreatedBy(userId);
        scenario.setCreatedByName(username);
        scenario.setCreatedAt(LocalDateTime.now());
        scenarioMapper.insert(scenario);
        return toVO(scenario);
    }

    public List<ScenarioVO> list(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return scenarioMapper.selectList(Wrappers.<Scenario>lambdaQuery()
                        .eq(Scenario::getTenantId, tenantId)
                        .eq(Scenario::getDeleteFlag, false)
                        .orderByDesc(Scenario::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(this::toVO)
                .toList();
    }

    private ScenarioResultVO calculate(ScenarioCreateDTO request, Long tenantId) {
        if (request == null || request.datasetVersionId() == null) {
            throw new IllegalArgumentException("datasetVersionId is required");
        }
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, request.datasetVersionId())
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        BigDecimal price = pct(request.priceChangePct());
        BigDecimal volume = pct(request.volumeChangePct());
        BigDecimal cost = pct(request.costChangePct());
        MetricResultVO revenue = metricQueryService.query(
                METRIC_REVENUE, request.datasetVersionId(), tenantId);
        MetricResultVO grossProfit = metricQueryService.query(
                METRIC_GROSS_PROFIT, request.datasetVersionId(), tenantId);
        BigDecimal baseRevenue = revenue.value() == null ? BigDecimal.ZERO : revenue.value();
        BigDecimal baseGrossProfit = grossProfit.value() == null ? BigDecimal.ZERO : grossProfit.value();

        BigDecimal volumeFactor = BigDecimal.ONE.add(volume.movePointLeft(2));
        BigDecimal priceFactor = BigDecimal.ONE.add(price.movePointLeft(2));
        BigDecimal costFactor = BigDecimal.ONE.add(cost.movePointLeft(2));
        BigDecimal scenarioRevenue = baseRevenue.multiply(volumeFactor).multiply(priceFactor);
        BigDecimal baseCost = baseRevenue.subtract(baseGrossProfit);
        BigDecimal scenarioCost = baseCost.multiply(volumeFactor).multiply(costFactor);
        BigDecimal scenarioGrossProfit = scenarioRevenue.subtract(scenarioCost);
        BigDecimal margin = scenarioRevenue.compareTo(BigDecimal.ZERO) == 0 ? null
                : scenarioGrossProfit.divide(scenarioRevenue, MARGIN_SCALE, RoundingMode.HALF_UP);
        return new ScenarioResultVO(request.datasetVersionId(),
                money(baseRevenue), money(scenarioRevenue),
                money(scenarioRevenue.subtract(baseRevenue)),
                money(baseGrossProfit), money(scenarioGrossProfit),
                money(scenarioGrossProfit.subtract(baseGrossProfit)),
                margin,
                List.of("PRICE_EFFECT", "VOLUME_EFFECT", "COST_EFFECT"));
    }

    private static BigDecimal pct(BigDecimal value) {
        BigDecimal safe = value == null ? BigDecimal.ZERO : value;
        if (safe.compareTo(MIN_PCT) < 0 || safe.compareTo(MAX_PCT) > 0) {
            throw new IllegalArgumentException("assumption percentage must be between -50 and 100");
        }
        return safe;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize scenario");
        }
    }

    private ScenarioVO toVO(Scenario scenario) {
        try {
            Assumptions assumptions = objectMapper.readValue(scenario.getAssumptions(),
                    Assumptions.class);
            ScenarioResultVO result = objectMapper.readValue(scenario.getResult(),
                    ScenarioResultVO.class);
            return new ScenarioVO(scenario.getId(), scenario.getName(),
                    scenario.getScenarioType(), scenario.getDatasetVersionId(),
                    new ScenarioVO.ScenarioAssumptions(assumptions.priceChangePct(),
                            assumptions.volumeChangePct(), assumptions.costChangePct()),
                    result, scenario.getStatus(), scenario.getCreatedByName(),
                    scenario.getCreatedAt());
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read scenario snapshot");
        }
    }

    private record Assumptions(BigDecimal priceChangePct, BigDecimal volumeChangePct,
                               BigDecimal costChangePct) {
    }
}

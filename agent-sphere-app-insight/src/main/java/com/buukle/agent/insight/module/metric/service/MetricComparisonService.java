package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.DatasetPeriodVO;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.metric.dto.MetricBenchmarkVO;
import com.buukle.agent.insight.module.metric.dto.MetricBasis;
import com.buukle.agent.insight.module.metric.dto.MetricComparisonVO;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Resolves immutable, same-definition comparisons for a frozen report fact. */
@Service
public class MetricComparisonService {
    private static final String COMPUTED = MetricResultStatus.COMPUTED.name();
    private static final String RATIO = "RATIO";
    private static final String AVAILABLE = "AVAILABLE";
    private static final String MISSING = "MISSING";
    private static final String CONFLICT = "CONFLICT";
    private static final String MISSING_HISTORY = "MISSING_HISTORY";
    private static final String INCOMPARABLE_VERSION = "INCOMPARABLE_VERSION";
    private static final String INCOMPARABLE_DEFINITION = "INCOMPARABLE_DEFINITION";
    private static final String CURRENT_UNAVAILABLE = "CURRENT_UNAVAILABLE";
    private static final String BENCHMARK_MISSING = "BENCHMARK_MISSING";
    private static final String BENCHMARK_VALUE_MISSING = "BENCHMARK_VALUE_MISSING";
    private static final String TARGET_CONFLICT = "TARGET_CONFLICT";
    private static final String ZERO_BASELINE = "ZERO_BASELINE";
    private static final int CHANGE_SCALE = 8;

    private final MetricResultMapper resultMapper;
    private final DatasetService datasets;
    private final MetricBenchmarkService benchmarkService;
    private final MetricGoalService goalService;

    public MetricComparisonService(MetricResultMapper resultMapper, DatasetService datasets,
                                   MetricBenchmarkService benchmarkService,
                                   MetricGoalService goalService) {
        this.resultMapper = resultMapper;
        this.datasets = datasets;
        this.benchmarkService = benchmarkService;
        this.goalService = goalService;
    }

    /**
     * Resolve the immediately preceding and year-ago business months only. The caller's
     * metric definition and scope are part of the comparison identity.
     */
    public MetricComparisonVO resolve(Long tenantId, String packCode, String metricCode,
                                      String metricVersion, String formulaSnapshot, String unit,
                                      String period, String scopeType, String scopeKey,
                                      BigDecimal currentValue, String currentStatus) {
        if (tenantId == null || !StringUtils.hasText(packCode) || !StringUtils.hasText(metricCode)
                || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant, packCode, metricCode and period are required");
        }
        YearMonth current = parse(period);
        String previousPeriod = current.minusMonths(1).toString();
        String yearAgoPeriod = current.minusYears(1).toString();
        List<String> periods = List.of(previousPeriod, yearAgoPeriod);
        List<MetricResult> rows = comparableRows(tenantId, packCode, metricCode, scopeType, scopeKey, periods);
        boolean currentComparable = COMPUTED.equals(currentStatus) && currentValue != null
                && StringUtils.hasText(metricVersion) && StringUtils.hasText(formulaSnapshot)
                && StringUtils.hasText(unit);
        MetricComparisonVO.Point previous = historical(tenantId, previousPeriod, rows, metricVersion,
                formulaSnapshot, unit, scopeType, scopeKey, currentValue, currentComparable);
        MetricComparisonVO.Point yearAgo = historical(tenantId, yearAgoPeriod, rows, metricVersion,
                formulaSnapshot, unit, scopeType, scopeKey, currentValue, currentComparable);

        List<MetricBenchmarkVO> activeBenchmarks = benchmarkService.applicable(
                tenantId, packCode, metricCode, scopeType, scopeKey, period);
        List<MetricComparisonVO.Point> benchmarkPoints = benchmarkPoints(activeBenchmarks, period,
                currentValue, unit);
        MetricComparisonVO.Point benchmark = benchmarkPoints.isEmpty()
                ? missingBenchmark(period, BENCHMARK_MISSING) : benchmarkPoints.getFirst();
        if (benchmarkPoints.isEmpty() && activeBenchmarks.stream().anyMatch(item -> item.value() == null)) {
            benchmark = missingBenchmark(period, BENCHMARK_VALUE_MISSING);
        }

        List<MetricGoalVO> approvedGoals = goalService.approved(tenantId, metricCode, period);
        MetricComparisonVO.Point target = target(approvedGoals, period, currentValue, unit);
        return new MetricComparisonVO(previous, yearAgo, benchmark, benchmarkPoints, target);
    }

    private List<MetricResult> comparableRows(Long tenantId, String packCode, String metricCode,
                                               String scopeType, String scopeKey, List<String> periods) {
        return resultMapper.selectList(Wrappers.<MetricResult>lambdaQuery()
                .eq(MetricResult::getTenantId, tenantId)
                .eq(MetricResult::getPackCode, packCode)
                .eq(MetricResult::getMetricCode, metricCode)
                .in(MetricResult::getPeriod, periods)
                .eq(MetricResult::getScopeType, scopeType)
                .eq(scopeKey != null, MetricResult::getScopeKey, scopeKey)
                .isNull(scopeKey == null, MetricResult::getScopeKey)
                .isNull(MetricResult::getDimensions)
                .eq(MetricResult::getDeleteFlag, false)
                .orderByDesc(MetricResult::getId));
    }

    private MetricComparisonVO.Point historical(Long tenantId, String period, List<MetricResult> rows,
                                                String metricVersion, String formulaSnapshot, String unit,
                                                String scopeType, String scopeKey, BigDecimal currentValue,
                                                boolean currentComparable) {
        DatasetRef reference = datasetReference(tenantId, period);
        if (reference == null) {
            return missing(period, MISSING_HISTORY);
        }
        if (reference.reason() != null) {
            return missing(period, reference.reason());
        }
        if (!currentComparable) {
            return missing(period, CURRENT_UNAVAILABLE);
        }
        List<MetricResult> periodRows = rows.stream()
                .filter(item -> period.equals(item.getPeriod())
                        && Objects.equals(reference.id(), item.getDatasetVersionId()))
                .toList();
        MetricResult match = periodRows.stream()
                .filter(item -> compatible(item, metricVersion, formulaSnapshot, unit, scopeType, scopeKey))
                .max(Comparator.comparing(MetricResult::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
        if (match == null) {
            return missing(period, periodRows.isEmpty() ? MISSING_HISTORY : INCOMPARABLE_DEFINITION);
        }
        String reason = resultReason(match);
        MetricComparisonVO.Point point = resultPoint(match, reference, reason);
        return withDelta(point, currentValue, unit);
    }

    private static boolean compatible(MetricResult result, String metricVersion, String formulaSnapshot,
                                      String unit, String scopeType, String scopeKey) {
        return Objects.equals(metricVersion, result.getMetricVersion())
                && Objects.equals(formulaSnapshot, result.getFormulaSnapshot())
                && Objects.equals(unit, result.getUnit())
                && Objects.equals(scopeType, result.getScopeType())
                && Objects.equals(scopeKey, result.getScopeKey());
    }

    private static MetricComparisonVO.Point resultPoint(MetricResult result, DatasetRef reference,
                                                        String reason) {
        MetricBasis basis = MetricBasis.read(result.getSourceRef());
        Map<String, Long> sourceVersions = basis == null || basis.sourceVersionIds() == null
                ? Collections.emptyMap() : basis.sourceVersionIds();
        return new MetricComparisonVO.Point(result.getPeriod(), result.getStatus(), reason, result.getValue(),
                result.getUnit(), result.getId(), result.getDatasetVersionId(), reference.version(),
                result.getAsOf() == null ? null : result.getAsOf().toString(), result.getMetricVersion(),
                result.getFormulaSnapshot(), result.getScopeType(), result.getScopeKey(), sourceVersions,
                null, null, null, null, null, null, null, null, null);
    }

    private List<MetricComparisonVO.Point> benchmarkPoints(List<MetricBenchmarkVO> benchmarks, String period,
                                                            BigDecimal currentValue, String unit) {
        List<MetricComparisonVO.Point> points = new ArrayList<>();
        for (MetricBenchmarkVO benchmark : benchmarks) {
            if (benchmark.value() == null) continue;
            MetricComparisonVO.Point point = new MetricComparisonVO.Point(period, AVAILABLE, null,
                    benchmark.value(), unit, null, null, null, null, null, null, benchmark.scopeType(),
                    benchmark.scopeKey(), Collections.emptyMap(), benchmark.id(), benchmark.benchmarkType(),
                    benchmark.name(), benchmark.source(), benchmark.id() == null ? null : String.valueOf(benchmark.id()),
                    null, null, null, null);
            points.add(withDelta(point, currentValue, unit));
        }
        return List.copyOf(points);
    }

    private MetricComparisonVO.Point target(List<MetricGoalVO> goals, String period, BigDecimal currentValue,
                                            String unit) {
        if (goals == null || goals.isEmpty()) return null;
        List<BigDecimal> values = goals.stream().map(MetricGoalVO::targetValue).filter(Objects::nonNull).distinct().toList();
        if (values.size() != 1) {
            String source = goals.stream().map(MetricGoalVO::source).filter(StringUtils::hasText)
                    .findFirst().orElse(null);
            return new MetricComparisonVO.Point(period, CONFLICT, TARGET_CONFLICT, null, unit,
                    null, null, null, null, null, null, "ALL", null, Collections.emptyMap(),
                    null, "TARGET", "Approved target", source, null, null, null, null, null);
        }
        MetricGoalVO goal = goals.getFirst();
        MetricComparisonVO.Point point = new MetricComparisonVO.Point(period, AVAILABLE, null, values.getFirst(),
                StringUtils.hasText(goal.unit()) ? goal.unit() : unit, null, null, null, null, null, null,
                "ALL", null, Collections.emptyMap(), null, "TARGET", "Approved target", goal.source(),
                goal.id() == null ? null : String.valueOf(goal.id()), null, null, null, null);
        return withDelta(point, currentValue, unit);
    }

    private DatasetRef datasetReference(Long tenantId, String period) {
        DatasetVersionVO release = datasets.currentRelease(tenantId, period);
        if (release != null && release.id() != null) {
            return new DatasetRef(release.id(), release.version(), release.asOf(), null);
        }
        var periods = datasets.periods(tenantId);
        if (periods == null || periods.items() == null) return null;
        DatasetPeriodVO item = periods.items().stream()
                .filter(candidate -> period.equals(candidate.period())).findFirst().orElse(null);
        if (item == null) return null;
        if (item.versions() != null && item.versions().size() > 1) {
            return new DatasetRef(null, null, null, INCOMPARABLE_VERSION);
        }
        if (item.versions() != null && item.versions().size() == 1) {
            var version = item.versions().getFirst();
            return version.id() == null ? null : new DatasetRef(version.id(), version.version(), version.asOf(), null);
        }
        return item.datasetVersionId() == null ? null
                : new DatasetRef(item.datasetVersionId(), item.version(), item.asOf(), null);
    }

    private static String resultReason(MetricResult result) {
        if (result.getValue() != null) return null;
        MetricBasis basis = MetricBasis.read(result.getSourceRef());
        if (basis != null && StringUtils.hasText(basis.reason())) return basis.reason();
        if (MetricResultStatus.NOT_CALCULABLE.name().equals(result.getStatus())) return "ZERO_DENOMINATOR";
        return basis == null ? result.getStatus() : basis.missingInputs();
    }

    private static MetricComparisonVO.Point missing(String period, String reason) {
        return new MetricComparisonVO.Point(period, MISSING, reason, null, null, null, null, null, null,
                null, null, null, null, Collections.emptyMap(), null, null, null, null, null,
                null, null, null, null);
    }

    private static MetricComparisonVO.Point missingBenchmark(String period, String reason) {
        return new MetricComparisonVO.Point(period, MISSING, reason, null, null, null, null, null, null,
                null, null, "ALL", null, Collections.emptyMap(), null, "BENCHMARK", null, null, null,
                null, null, null, null);
    }

    private static MetricComparisonVO.Point withDelta(MetricComparisonVO.Point point, BigDecimal current,
                                                       String currentUnit) {
        if (point == null || point.value() == null || current == null) return point;
        BigDecimal delta = current.subtract(point.value());
        if (RATIO.equals(currentUnit)) {
            return copy(point, delta, null, delta.movePointRight(2), null);
        }
        if (point.value().signum() == 0) {
            return copy(point, delta, null, null, ZERO_BASELINE);
        }
        BigDecimal relative = delta.divide(point.value(), CHANGE_SCALE, RoundingMode.HALF_UP);
        return copy(point, delta, relative, null, null);
    }

    private static MetricComparisonVO.Point copy(MetricComparisonVO.Point point, BigDecimal delta,
                                                  BigDecimal relative, BigDecimal points, String reason) {
        return new MetricComparisonVO.Point(point.period(), point.status(), point.reason(), point.value(), point.unit(),
                point.resultId(), point.datasetVersionId(), point.datasetVersion(), point.asOf(), point.metricVersion(),
                point.formulaSnapshot(), point.scopeType(), point.scopeKey(), point.sourceVersionIds(),
                point.benchmarkId(), point.benchmarkType(), point.name(), point.source(), point.version(), delta,
                relative, points, reason);
    }

    private static YearMonth parse(String period) {
        try {
            return YearMonth.parse(period.trim());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("period must be yyyy-MM", e);
        }
    }

    private record DatasetRef(Long id, String version, java.time.LocalDate asOf, String reason) { }
}

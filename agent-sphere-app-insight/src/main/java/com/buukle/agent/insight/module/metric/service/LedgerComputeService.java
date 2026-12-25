package com.buukle.agent.insight.module.metric.service;

import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.metric.LedgerFilterRegistry;
import com.buukle.agent.insight.module.metric.dto.MetricBasis;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recomputes every operations-ledger metric for a released business month and stores immutable
 * result snapshots. Metrics are evaluated in dependency order so {@code metric(CODE)} references
 * resolve to values already computed in the same run.
 */
@Service
public class LedgerComputeService {

    private static final Pattern METRIC_REF = Pattern.compile("metric\\(([A-Za-z0-9_.\\-]+)\\)");
    private static final String SCOPE_ALL = "ALL";

    private final PackRegistry packRegistry;
    private final MetricDefinitionService definitions;
    private final MetricResultMapper results;
    private final LedgerReleaseService releases;
    private final LedgerFilterRegistry filters;
    private final com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper rows;
    private final com.buukle.agent.insight.module.dataset.mapper.LedgerJoinMapper join;
    private final MetricGoalService goals;
    private final MetricFormulaEngine engine = new MetricFormulaEngine();

    public LedgerComputeService(PackRegistry packRegistry, MetricDefinitionService definitions,
                                MetricResultMapper results, LedgerReleaseService releases,
                                LedgerFilterRegistry filters,
                                com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper rows,
                                com.buukle.agent.insight.module.dataset.mapper.LedgerJoinMapper join,
                                MetricGoalService goals) {
        this.packRegistry = packRegistry;
        this.definitions = definitions;
        this.results = results;
        this.releases = releases;
        this.filters = filters;
        this.rows = rows;
        this.join = join;
        this.goals = goals;
    }

    @Transactional
    public List<MetricResult> compute(Long tenantId, String period, Long userId, String username) {
        if (tenantId == null || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant and business month are required");
        }
        PackManifest manifest = packRegistry.require(LedgerWorkbookImportService.LEDGER_PACK);
        LedgerReleaseVO release = releases.review(tenantId, period).current();
        if (release == null) {
            throw new IllegalArgumentException("no published ledger release for " + period);
        }
        definitions.sync(tenantId, LedgerWorkbookImportService.LEDGER_PACK, manifest);
        LocalDate asOf = YearMonth.parse(period).atDay(1);
        Map<String, Long> sourceVersions = new LinkedHashMap<>();
        for (LedgerReleaseVO.Source source : release.sources()) {
            sourceVersions.put(source.objectType(), source.datasetVersionId());
        }
        Map<String, BigDecimal> computed = new HashMap<>();
        List<MetricResult> saved = new ArrayList<>();
        for (PackManifest.Metric metric : order(manifest.metrics())) {
            saved.add(evaluateMetric(tenantId, manifest, metric, period, asOf, release,
                    sourceVersions, computed, userId, username));
        }
        return saved;
    }

    private MetricResult evaluateMetric(Long tenantId, PackManifest manifest, PackManifest.Metric metric,
                                        String period, LocalDate asOf, LedgerReleaseVO release,
                                        Map<String, Long> sourceVersions, Map<String, BigDecimal> computed,
                                        Long userId, String username) {
        LedgerValueProvider provider = new LedgerValueProvider(tenantId, period, manifest, filters,
                rows, join, goals, computed);
        BigDecimal value = null;
        String status = MetricResultStatus.COMPUTED.name();
        String reason = null;
        try {
            value = engine.evaluate(metric.formula(), provider);
            if (value == null) {
                status = MetricResultStatus.MISSING_INPUT.name();
                reason = "required input missing";
            }
        } catch (IllegalArgumentException e) {
            status = MetricResultStatus.NOT_CALCULABLE.name();
            reason = e.getMessage();
        }
        if (value != null) {
            computed.put(metric.code(), value);
        }
        MetricResult result = new MetricResult();
        result.setTenantId(tenantId);
        result.setPackCode(LedgerWorkbookImportService.LEDGER_PACK);
        result.setMetricCode(metric.code());
        result.setMetricVersion(manifest.version());
        result.setDatasetVersionId(release.datasetVersionId());
        result.setPeriod(period);
        result.setAsOf(asOf);
        result.setScopeType(SCOPE_ALL);
        result.setValue(value);
        result.setNumerator(provider.lastNumerator());
        result.setDenominator(provider.lastDenominator());
        result.setUnit(metric.unit());
        result.setFormulaSnapshot(metric.formula());
        result.setSourceRef(new MetricBasis(null, null, sourceVersions, null, reason).encode());
        result.setStatus(status);
        result.setDeleteFlag(false);
        results.insert(result);
        return result;
    }

    /** Orders metrics so referenced metrics compute first; unresolved references compute last. */
    private static List<PackManifest.Metric> order(List<PackManifest.Metric> metrics) {
        List<PackManifest.Metric> ordered = new ArrayList<>();
        Set<String> done = new HashSet<>();
        boolean progress = true;
        while (ordered.size() < metrics.size() && progress) {
            progress = false;
            for (PackManifest.Metric metric : metrics) {
                if (done.contains(metric.code())) {
                    continue;
                }
                if (dependencies(metric.formula()).stream().allMatch(done::contains)) {
                    ordered.add(metric);
                    done.add(metric.code());
                    progress = true;
                }
            }
        }
        for (PackManifest.Metric metric : metrics) {
            if (!done.contains(metric.code())) {
                ordered.add(metric);
                done.add(metric.code());
            }
        }
        return ordered;
    }

    private static Set<String> dependencies(String formula) {
        Set<String> refs = new HashSet<>();
        if (formula == null) {
            return refs;
        }
        Matcher matcher = METRIC_REF.matcher(formula);
        while (matcher.find()) {
            refs.add(matcher.group(1));
        }
        return refs;
    }
}

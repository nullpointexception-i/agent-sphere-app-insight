package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.dataset.dto.CostGroup;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.ManufacturingCostRow;
import com.buukle.agent.insight.module.dataset.service.CostGroupingService;
import com.buukle.agent.insight.module.dataset.service.ManufacturingCostService;
import com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine;
import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.buukle.agent.insight.pack.PackManifest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Freezes product cost rankings against the report's selected cost source and metric evidence. */
@Service
@RequiredArgsConstructor
public class CostRankingService {
    private static final String MATERIAL = "material_cost";
    private static final String LABOR = "labor_cost";
    private static final String OVERHEAD = "manufacturing_overhead";
    private static final String DIRECT_COST = CostRanking.DIRECT_COST;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Comparator<CostRanking.Group> ORDER = Comparator
            .comparing(CostRanking.Group::value, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(CostRanking.Group::key);
    private final CostGroupingService costs;
    private final MetricFormulaEngine formulas = new MetricFormulaEngine();

    @Value("${insight.security.cost-detail-roles:}")
    private List<String> detailRoles = List.of();

    List<CostRanking.Result> freeze(Long tenant, DatasetVersionVO release, ReportMetric fact,
                                    PackManifest pack, List<CostRanking> rules) {
        if (rules.isEmpty()) return List.of();
        Long source = requireSource(release, fact);
        var metric = pack.metrics().stream().filter(item -> DIRECT_COST.equals(item.code())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("cost ranking metric unavailable"));
        var groups = reconciled(tenant, release, fact);
        var frozen = groups.stream().map(group -> calculate(group, metric.formula()))
                .sorted(ORDER).toList();
        return rules.stream().map(rule -> new CostRanking.Result(rule, source, pack.version(), metric.formula(),
                metric.unit(), frozen.stream().limit(rule.limit()).toList())).toList();
    }

    CostRanking.Rows rows(Long reportId, Long tenant, DatasetVersionVO release, ReportMetric fact,
                          CostRanking.Result result, int position, int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("invalid cost detail page");
        }
        Long source = requireSource(release, fact);
        if (!source.equals(result.costVersionId()) || position < 1 || position > result.groups().size()) {
            throw new IllegalArgumentException("cost group unavailable");
        }
        CostRanking.Group group = result.groups().get(position - 1);
        List<ManufacturingCostRow> rows = costs.rows(tenant, release, result.rule().dimension(), group.key(),
                (long) (page - 1) * size, size);
        if (rows.stream().anyMatch(row -> !group.key().equals(row.productCode()))) {
            throw new IllegalArgumentException("cost rows conflict with frozen group");
        }
        var sourceInfo = ManufacturingCostService.source(release);
        if (sourceInfo == null || sourceInfo.id() == null) {
            throw new IllegalArgumentException("cost version not selected");
        }
        return new CostRanking.Rows(reportId, fact.period(), release.id(), source, result.rule(), group.key(),
                page, size, group.rowCount(), new ImportSourceVO(sourceInfo.fileName(), sourceInfo.sheetName()), rows);
    }

    boolean authorized(com.buukle.agent.insight.security.dto.AsClaims claims) {
        return claims.userId() != null && claims.roles().stream().filter(StringUtils::hasText)
                .anyMatch(detailRoles::contains);
    }

    private Long requireSource(DatasetVersionVO release, ReportMetric fact) {
        var source = ManufacturingCostService.source(release);
        Map<String, Long> ids = fact.basis() == null ? null : fact.basis().sourceVersionIds();
        Long referenced = ids == null ? null : ids.get(MonthlyReleaseService.COST);
        if (source == null || referenced == null || !source.id().equals(referenced)
                || !release.id().equals(fact.datasetVersionId()) || !release.asOf().toString().equals(fact.asOf())
                || !release.businessMonth().equals(fact.period()) || !DIRECT_COST.equals(fact.code())
                || !MetricResultStatus.COMPUTED.name().equals(fact.status()) || fact.value() == null) {
            throw new IllegalArgumentException("cost version conflicts with report evidence");
        }
        return source.id();
    }

    private List<CostGroup> reconciled(Long tenant, DatasetVersionVO release, ReportMetric fact) {
        var groups = costs.groups(tenant, release, CostRanking.PRODUCT_CODE);
        Map<String, BigDecimal> inputs = fact.basis().inputs();
        if (inputs == null) throw new IllegalArgumentException("cost group totals conflict with report evidence");
        var material = sum(groups, MATERIAL);
        var labor = sum(groups, LABOR);
        var overhead = sum(groups, OVERHEAD);
        var source = ManufacturingCostService.source(release);
        if (groups.isEmpty() || source == null || groups.stream().mapToLong(CostGroup::rowCount).sum() != source.rowCount()
                || !equals(material, inputs.get(MATERIAL)) || !equals(labor, inputs.get(LABOR))
                || !equals(overhead, inputs.get(OVERHEAD)) || !equals(material.add(labor).add(overhead), fact.value())) {
            throw new IllegalArgumentException("cost group totals conflict with report evidence");
        }
        return groups;
    }

    private CostRanking.Group calculate(CostGroup group, String formula) {
        BigDecimal value = formulas.evaluate(formula, new MetricFormulaEngine.MetricValueProvider() {
            @Override
            public BigDecimal sum(String field) {
                return switch (field) {
                    case MATERIAL -> group.materialCost();
                    case LABOR -> group.laborCost();
                    case OVERHEAD -> group.manufacturingOverhead();
                    default -> throw new IllegalArgumentException("unsupported cost ranking field");
                };
            }

            @Override
            public BigDecimal metric(String code) {
                throw new IllegalArgumentException("unsupported cost ranking dependency");
            }
        });
        return new CostRanking.Group(group.productCode(), group.materialCost(), group.laborCost(),
                group.manufacturingOverhead(), value, group.rowCount(),
                value == null ? MetricResultStatus.NOT_CALCULABLE : MetricResultStatus.COMPUTED);
    }

    private static BigDecimal sum(List<CostGroup> groups, String field) {
        return groups.stream().map(group -> switch (field) {
            case MATERIAL -> group.materialCost();
            case LABOR -> group.laborCost();
            case OVERHEAD -> group.manufacturingOverhead();
            default -> throw new IllegalArgumentException("unknown cost field");
        }).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static boolean equals(BigDecimal actual, BigDecimal expected) {
        return expected != null && actual.compareTo(expected) == 0;
    }
}

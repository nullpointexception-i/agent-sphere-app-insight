package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.PaidOrderRow;
import com.buukle.agent.insight.module.dataset.dto.PaidSalesGroup;
import com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService;
import com.buukle.agent.insight.module.dataset.service.SalesGroupingService;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.service.MetricFormulaEngine;
import com.buukle.agent.insight.module.report.dto.SalesRanking;
import com.buukle.agent.insight.module.report.dto.SalesRanking.Group;
import com.buukle.agent.insight.module.report.dto.SalesRanking.Result;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.buukle.agent.insight.pack.PackManifest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** Re-evaluate the approved formula on paid group totals before ranking or limiting. */
@Service
@RequiredArgsConstructor
public class SalesRankingService {
    private static final String GROSS = "gross_gmv";
    private static final String REFUND = "refund_amount";
    private static final String PAID_ROWS = "paidRows";
    private static final Comparator<Group> ORDER = Comparator
            .comparing(Group::value, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Group::key);
    private final SalesGroupingService sales;
    private final MetricFormulaEngine formulas = new MetricFormulaEngine();

    List<Result> freeze(Long tenant, DatasetVersionVO release, ReportMetric fact, PackManifest pack,
                        List<SalesRanking> rules) {
        if (rules.isEmpty()) return List.of();
        Long source = requireSource(release, fact);
        var dimensions = new HashMap<String, List<PaidSalesGroup>>();
        var results = new ArrayList<Result>();
        for (var rule : rules) {
            var metric = pack.metrics().stream().filter(item -> rule.metricCode().equals(item.code())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("ranking metric unavailable"));
            var totals = dimensions.computeIfAbsent(rule.dimension(), key ->
                    reconciled(sales.groups(tenant, release, key), fact));
            var groups = totals.stream().map(group -> calculate(group, metric.formula()))
                    .sorted(ORDER).limit(rule.limit()).toList();
            results.add(new Result(rule, source, pack.version(), metric.formula(), metric.unit(), groups));
        }
        return List.copyOf(results);
    }

    SalesRanking.Orders orders(Long reportId, Long tenant, DatasetVersionVO release, ReportMetric fact,
                               Result result, int position) {
        Long source = requireSource(release, fact);
        if (!source.equals(result.salesVersionId()) || position < 1 || position > result.groups().size()) {
            throw new IllegalArgumentException("sales group unavailable");
        }
        Group group = result.groups().get(position - 1);
        var rows = sales.orders(tenant, release, result.rule().dimension(), group.key());
        var gross = rows.stream().map(PaidOrderRow::grossGmv).reduce(BigDecimal.ZERO, BigDecimal::add);
        var refunds = rows.stream().map(PaidOrderRow::refundAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (rows.size() != group.rowCount() || gross.compareTo(group.grossGmv()) != 0
                || refunds.compareTo(group.refundAmount()) != 0) {
            throw new IllegalArgumentException("orders conflict with frozen sales group");
        }
        return new SalesRanking.Orders(reportId, fact.period(), release.id(), source, result.rule(), group.key(), rows);
    }

    private Long requireSource(DatasetVersionVO release, ReportMetric fact) {
        Long source = sales.sourceId(release);
        var ids = fact.basis().sourceVersionIds();
        Long referenced = ids == null ? fact.datasetVersionId() : ids.get(MonthlyReleaseService.SALES);
        if (source == null || !source.equals(referenced) || !release.id().equals(fact.datasetVersionId())
                || !release.asOf().toString().equals(fact.asOf()) || !release.businessMonth().equals(fact.period())) {
            throw new IllegalArgumentException("sales version conflicts with report evidence");
        }
        return source;
    }

    private static List<PaidSalesGroup> reconciled(List<PaidSalesGroup> groups, ReportMetric fact) {
        var inputs = fact.basis().inputs();
        var gross = groups.stream().map(PaidSalesGroup::grossGmv).reduce(BigDecimal.ZERO, BigDecimal::add);
        var refunds = groups.stream().map(PaidSalesGroup::refundAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        var paidRows = inputs.get(PAID_ROWS);
        long groupedRows = groups.stream().mapToLong(PaidSalesGroup::rowCount).sum();
        if (groups.isEmpty() || (paidRows != null && paidRows.compareTo(BigDecimal.valueOf(groupedRows)) != 0)
                || gross.compareTo(inputs.get(GROSS)) != 0 || refunds.compareTo(inputs.get(REFUND)) != 0) {
            throw new IllegalArgumentException("sales group totals conflict with report evidence");
        }
        return groups;
    }

    private Group calculate(PaidSalesGroup group, String formula) {
        var value = formulas.evaluate(formula, new MetricFormulaEngine.MetricValueProvider() {
            @Override
            public BigDecimal sum(String field) {
                return switch (field) {
                    case GROSS -> group.grossGmv();
                    case REFUND -> group.refundAmount();
                    default -> throw new IllegalArgumentException("unsupported sales ranking field");
                };
            }

            @Override
            public BigDecimal metric(String code) {
                throw new IllegalArgumentException("unsupported sales ranking dependency");
            }
        });
        return new Group(group.key(), group.grossGmv(), group.refundAmount(), group.rowCount(), value,
                value == null ? MetricResultStatus.NOT_CALCULABLE : MetricResultStatus.COMPUTED);
    }
}

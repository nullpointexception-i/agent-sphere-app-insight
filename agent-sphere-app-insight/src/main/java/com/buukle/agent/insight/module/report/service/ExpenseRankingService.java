package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.ExpenseCategory;
import com.buukle.agent.insight.module.dataset.dto.ExpenseGroup;
import com.buukle.agent.insight.module.dataset.dto.ExpenseRow;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.service.ExpenseGroupingService;
import com.buukle.agent.insight.module.dataset.service.ExpenseService;
import com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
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

/** Freezes variable-cost account groups against the report's selected expense source. */
@Service
@RequiredArgsConstructor
public class ExpenseRankingService {
    private static final String VARIABLE_COST = ExpenseRanking.VARIABLE_COST;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Comparator<ExpenseRanking.Group> ORDER = Comparator
            .comparing(ExpenseRanking.Group::value, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(ExpenseRanking.Group::key);
    private final ExpenseGroupingService expenses;

    @Value("${insight.security.expense-detail-roles:}")
    private List<String> detailRoles = List.of();

    List<ExpenseRanking.Result> freeze(Long tenant, DatasetVersionVO release, ReportMetric fact,
                                       PackManifest pack, List<ExpenseRanking> rules) {
        if (rules.isEmpty()) return List.of();
        Long source = requireSource(release, fact);
        var metric = pack.metrics().stream().filter(item -> VARIABLE_COST.equals(item.code())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("expense ranking metric unavailable"));
        var groups = reconciled(tenant, release, fact);
        var ordered = groups.stream().map(group -> new ExpenseRanking.Group(group.category(), group.amount(),
                        group.rowCount(), MetricResultStatus.COMPUTED)).sorted(ORDER).toList();
        return rules.stream().map(rule -> new ExpenseRanking.Result(rule, source, pack.version(), metric.formula(),
                metric.unit(), ordered.stream().limit(rule.limit()).toList())).toList();
    }

    ExpenseRanking.Rows rows(Long reportId, Long tenant, DatasetVersionVO release, ReportMetric fact,
                             ExpenseRanking.Result result, int position, int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("invalid expense detail page");
        }
        Long source = requireSource(release, fact);
        if (!source.equals(result.expenseVersionId()) || position < 1 || position > result.groups().size()) {
            throw new IllegalArgumentException("expense group unavailable");
        }
        ExpenseRanking.Group group = result.groups().get(position - 1);
        List<ExpenseRow> rows = expenses.rows(tenant, release, result.rule().dimension(), group.key(), group.value(),
                (long) (page - 1) * size, size);
        if (rows.stream().anyMatch(row -> row.amount() == null)) {
            throw new IllegalArgumentException("expense rows conflict with frozen group");
        }
        Source sourceInfo = ExpenseService.source(release, MonthlyReleaseService.EXPENSE);
        if (sourceInfo == null) throw new IllegalArgumentException("expense version not selected");
        return new ExpenseRanking.Rows(reportId, fact.period(), release.id(), source, result.rule(), group.key(),
                page, size, group.rowCount(), new ImportSourceVO(sourceInfo.fileName(), sourceInfo.sheetName()), rows);
    }

    boolean authorized(com.buukle.agent.insight.security.dto.AsClaims claims) {
        return claims.userId() != null && claims.roles().stream().filter(StringUtils::hasText)
                .anyMatch(detailRoles::contains);
    }

    private Long requireSource(DatasetVersionVO release, ReportMetric fact) {
        Source source = ExpenseService.source(release, MonthlyReleaseService.EXPENSE);
        Map<String, Long> ids = fact.basis() == null ? null : fact.basis().sourceVersionIds();
        Long referenced = ids == null ? null : ids.get(MonthlyReleaseService.EXPENSE);
        if (source == null || referenced == null || !source.id().equals(referenced)
                || !release.id().equals(fact.datasetVersionId()) || !release.asOf().toString().equals(fact.asOf())
                || !release.businessMonth().equals(fact.period()) || !VARIABLE_COST.equals(fact.code())
                || !MetricResultStatus.COMPUTED.name().equals(fact.status()) || fact.value() == null) {
            throw new IllegalArgumentException("expense version conflicts with report evidence");
        }
        return source.id();
    }

    private List<ExpenseGroup> reconciled(Long tenant, DatasetVersionVO release, ReportMetric fact) {
        var groups = expenses.groups(tenant, release, ExpenseRanking.EXPENSE_CATEGORY);
        var inputs = fact.basis().inputs();
        if (inputs == null) throw new IllegalArgumentException("expense group totals conflict with report evidence");
        var expected = ExpenseCategory.VARIABLE.stream().map(inputs::get).toList();
        if (groups.size() != ExpenseCategory.VARIABLE.size() || expected.stream().anyMatch(value -> value == null)
                || groups.stream().map(ExpenseGroup::amount).reduce(BigDecimal.ZERO, BigDecimal::add)
                        .compareTo(fact.value()) != 0) {
            throw new IllegalArgumentException("expense group totals conflict with report evidence");
        }
        for (ExpenseGroup group : groups) {
            BigDecimal expectedAmount = inputs.get(group.category());
            if (expectedAmount == null || group.amount().compareTo(expectedAmount) != 0) {
                throw new IllegalArgumentException("expense group totals conflict with report evidence");
            }
        }
        return groups;
    }
}

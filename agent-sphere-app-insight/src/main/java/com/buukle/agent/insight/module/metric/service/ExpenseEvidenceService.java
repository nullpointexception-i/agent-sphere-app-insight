package com.buukle.agent.insight.module.metric.service;

import com.buukle.agent.insight.module.dataset.dto.ExpenseCategory;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.ExpenseService;
import com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.buukle.agent.insight.module.metric.dto.ExpenseRowsVO;
import com.buukle.agent.insight.security.dto.AsClaims;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/** The client selects a frozen operand, never a ledger, month, or worksheet. */
@Service
@RequiredArgsConstructor
public class ExpenseEvidenceService {
    private static final int MAX_PAGE_SIZE = 100;
    private final MetricResultService results;
    private final DatasetService datasets;
    private final ExpenseService expenses;

    @Value("${insight.security.expense-detail-roles:}")
    private List<String> expenseRoles = List.of();
    @Value("${insight.security.after-sales-detail-roles:}")
    private List<String> serviceRoles = List.of();

    @Transactional(readOnly = true)
    public ExpenseRowsVO rows(AsClaims claims, Long resultId, String component, int page, int size) {
        boolean service = ExpenseCategory.SERVICE_FEE.equals(component);
        var allowed = service ? serviceRoles : expenseRoles;
        if (claims.userId() == null || claims.roles().stream().filter(StringUtils::hasText).noneMatch(allowed::contains)) {
            throw new SecurityException("ledger detail not authorized");
        }
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE || !StringUtils.hasText(component)
                || !service && !ExpenseCategory.VARIABLE.contains(component) && !ExpenseCategory.MANAGEMENT.equals(component)) {
            throw new IllegalArgumentException("invalid ledger component or page");
        }
        Long tenant = claims.tenantId();
        var result = results.detail(resultId, tenant);
        var basis = result.basis();
        if (!MetricExecutionService.EXPENSE_METRICS.contains(result.metricCode())
                || !MetricResultService.SCOPE_ALL.equals(result.scopeType()) || result.scopeKey() != null
                || basis == null || basis.sourceVersionIds() == null || basis.inputs() == null
                || basis.inputs().get(component) == null) {
            throw new IllegalArgumentException("expense evidence unavailable");
        }
        String table = service ? MonthlyReleaseService.AFTER_SALES : MonthlyReleaseService.EXPENSE;
        var release = datasets.version(result.datasetVersionId(), tenant);
        DatasetService.requirePublishedMonth(release, result.period());
        var source = ExpenseService.source(release, table);
        if (source == null || !source.id().equals(basis.sourceVersionIds().get(table))
                || !release.asOf().equals(result.asOf()) || !release.businessMonth().equals(result.period())) {
            throw new IllegalArgumentException("ledger conflicts with metric result");
        }
        var detail = expenses.rows(tenant, release, table, component, basis.inputs().get(component), (long) (page - 1) * size, size);
        return new ExpenseRowsVO(result.id(), result.period(), result.asOf(), release.id(), component, source.id(),
                new ImportSourceVO(source.fileName(), source.sheetName()), detail.total(), page, size, detail.rows());
    }
}

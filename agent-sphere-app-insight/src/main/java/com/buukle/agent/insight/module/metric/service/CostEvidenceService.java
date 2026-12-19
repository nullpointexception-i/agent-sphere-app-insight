package com.buukle.agent.insight.module.metric.service;

import com.buukle.agent.insight.module.dataset.dto.CostComponents;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.ManufacturingCostService;
import com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.buukle.agent.insight.module.metric.dto.CostRowsVO;
import com.buukle.agent.insight.security.dto.AsClaims;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/** Resolve the ledger through the frozen result. Clients cannot select independent source versions. */
@Service
@RequiredArgsConstructor
public class CostEvidenceService {
    private static final int MAX_PAGE_SIZE = 100;
    private final MetricResultService results;
    private final DatasetService datasets;
    private final ManufacturingCostService costs;

    @Value("${insight.security.cost-detail-roles:}")
    private List<String> detailRoles = List.of();

    @Transactional(readOnly = true)
    public CostRowsVO rows(AsClaims claims, Long resultId, int page, int size) {
        if (claims.userId() == null || claims.roles().stream().filter(StringUtils::hasText).noneMatch(detailRoles::contains)) {
            throw new SecurityException("cost detail not authorized");
        }
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("invalid cost detail page");
        }
        Long tenant = claims.tenantId();
        var result = results.detail(resultId, tenant);
        var basis = result.basis();
        if (!MetricExecutionService.COST_METRICS.contains(result.metricCode())
                || !MetricResultService.SCOPE_ALL.equals(result.scopeType()) || result.scopeKey() != null
                || basis == null || basis.sourceVersionIds() == null || basis.inputs() == null) {
            throw new IllegalArgumentException("cost evidence unavailable");
        }
        var release = datasets.version(result.datasetVersionId(), tenant);
        DatasetService.requirePublishedMonth(release, result.period());
        var source = ManufacturingCostService.source(release);
        if (source == null || !source.id().equals(basis.sourceVersionIds().get(MonthlyReleaseService.COST))
                || !release.asOf().equals(result.asOf()) || !release.businessMonth().equals(result.period())) {
            throw new IllegalArgumentException("cost source conflicts with metric result");
        }
        var totals = costs.summarize(tenant, release);
        for (String field : CostComponents.FIELDS) {
            var expected = basis.inputs().get(field);
            if (expected == null || totals == null || totals.amount(field) == null
                    || totals.amount(field).compareTo(expected) != 0) {
                throw new IllegalArgumentException("cost details conflict with frozen inputs");
            }
        }
        return new CostRowsVO(result.id(), result.period(), result.asOf(), release.id(), source.id(),
                new ImportSourceVO(source.fileName(), source.sheetName()), source.rowCount(), page, size,
                costs.rows(tenant, release, (long) (page - 1) * size, size));
    }
}

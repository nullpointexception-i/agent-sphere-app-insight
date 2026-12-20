package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.CostGroupingService;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.dataset.service.ExpenseGroupingService;
import com.buukle.agent.insight.module.dataset.service.SalesGroupingService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import com.buukle.agent.insight.module.report.dto.ReportOutlineDTO;
import com.buukle.agent.insight.module.report.dto.ReportOutlineVO;
import com.buukle.agent.insight.module.report.dto.ReportPerspectiveVO;
import com.buukle.agent.insight.module.report.dto.SalesRanking;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.List;

@Service
public class ReportOutlineService {

    private static final String ENTERPRISE_SCOPE = ReportPerspectiveCatalog.ENTERPRISE_SCOPE;
    private static final String SALES_KIND = "sales";
    private static final String COST_KIND = "cost";
    private static final String EXPENSE_KIND = "expense";
    private final DatasetService datasets;
    private final SalesGroupingService sales;
    private final CostGroupingService costs;
    private final ExpenseGroupingService expenses;
    private final MetricResultService metricResults;

    public ReportOutlineService(DatasetService datasets, SalesGroupingService sales) {
        this(datasets, sales, null, null, null);
    }

    public ReportOutlineService(DatasetService datasets, SalesGroupingService sales,
                                MetricResultService metricResults) {
        this(datasets, sales, null, null, metricResults);
    }

    @Autowired
    public ReportOutlineService(DatasetService datasets, SalesGroupingService sales,
                                CostGroupingService costs, ExpenseGroupingService expenses,
                                MetricResultService metricResults) {
        this.datasets = datasets;
        this.sales = sales;
        this.costs = costs;
        this.expenses = expenses;
        this.metricResults = metricResults;
    }

    public List<ReportPerspectiveVO> perspectives() {
        return ReportPerspectiveCatalog.perspectives();
    }

    public List<String> rankingOptions(String period, Long versionId, Long tenantId) {
        return rankingOptions(SALES_KIND, period, versionId, tenantId);
    }

    public List<String> rankingOptions(String kind, String period, Long versionId, Long tenantId) {
        var release = current(period, versionId, tenantId);
        return switch (kind == null ? SALES_KIND : kind.trim().toLowerCase()) {
            case SALES_KIND -> sales.dimensions(tenantId, release);
            case COST_KIND -> costs == null ? List.of() : costs.dimensions(tenantId, release);
            case EXPENSE_KIND -> expenses == null ? List.of() : expenses.dimensions(tenantId, release);
            default -> throw new IllegalArgumentException("unsupported ranking kind");
        };
    }

    public ReportOutlineVO confirm(ReportOutlineDTO request, Long tenantId) {
        var view = validateSelection(request, false);
        requireCurrent(request.period(), request.datasetVersionId(), tenantId);
        List<SalesRanking> salesRankings = empty(request.salesRankings());
        List<CostRanking> costRankings = empty(request.costRankings());
        List<ExpenseRanking> expenseRankings = empty(request.expenseRankings());
        var release = (salesRankings.isEmpty() && costRankings.isEmpty() && expenseRankings.isEmpty())
                ? null : datasets.version(request.datasetVersionId(), tenantId);
        if (!salesRankings.isEmpty()) SalesRanking.validate(salesRankings, sales.dimensions(tenantId, release));
        if (!costRankings.isEmpty()) {
            if (costs == null) throw new IllegalArgumentException("cost rankings are unavailable");
            CostRanking.validate(costRankings, costs.dimensions(tenantId, release));
        }
        if (!expenseRankings.isEmpty()) {
            if (expenses == null) throw new IllegalArgumentException("expense rankings are unavailable");
            ExpenseRanking.validate(expenseRankings, expenses.dimensions(tenantId, release));
        }
        List<Long> resultIds = normalizeResultIds(request.metricResultIds());
        if (metricResults != null) {
            metricResults.requireCompatible(tenantId, request.period(), request.datasetVersionId(),
                    ENTERPRISE_SCOPE, resultIds);
        }
        return new ReportOutlineVO(request.period(), request.datasetVersionId(), view.code(), ENTERPRISE_SCOPE,
                List.copyOf(request.sections()), List.copyOf(salesRankings), List.copyOf(costRankings),
                List.copyOf(expenseRankings), resultIds);
    }

    List<String> suggestionDimensions(ReportOutlineDTO request, Long tenantId) {
        var view = validateSelection(request, true);
        if (ReportPerspectiveCatalog.SALES.equals(view.code())) {
            requireCurrent(request.period(), request.datasetVersionId(), tenantId);
            var dimensions = sales.dimensions(tenantId, datasets.version(request.datasetVersionId(), tenantId));
            SalesRanking.validate(empty(request.salesRankings()), dimensions);
            return dimensions;
        }
        if (costs == null && expenses == null) return List.of();
        requireCurrent(request.period(), request.datasetVersionId(), tenantId);
        var release = datasets.version(request.datasetVersionId(), tenantId);
        var products = costs.dimensions(tenantId, release);
        var accounts = expenses.dimensions(tenantId, release);
        CostRanking.validate(empty(request.costRankings()), products);
        ExpenseRanking.validate(empty(request.expenseRankings()), accounts);
        return java.util.stream.Stream.concat(products.stream(), accounts.stream()).toList();
    }

    private ReportPerspectiveVO validateSelection(ReportOutlineDTO request, boolean allowEmpty) {
        ReportPerspectiveVO perspective = ReportPerspectiveCatalog.require(request.perspective());
        List<String> sections = request.sections();
        if (sections == null || (!allowEmpty && sections.isEmpty()) || sections.size() > perspective.sections().size()
                || sections.stream().anyMatch(code -> code == null || !perspective.sections().contains(code))
                || sections.stream().distinct().count() != sections.size()) {
            throw new IllegalArgumentException("select distinct chapters from this perspective");
        }
        boolean hasSales = request.salesRankings() != null && !request.salesRankings().isEmpty();
        boolean hasCost = request.costRankings() != null && !request.costRankings().isEmpty();
        boolean hasExpense = request.expenseRankings() != null && !request.expenseRankings().isEmpty();
        if (hasSales && (sections.isEmpty() || !ReportPerspectiveCatalog.SALES.equals(perspective.code()))) {
            throw new IllegalArgumentException("select sales rankings in the sales perspective");
        }
        if ((hasCost || hasExpense) && ReportPerspectiveCatalog.SALES.equals(perspective.code())) {
            throw new IllegalArgumentException("select cost rankings outside the sales perspective");
        }
        return perspective;
    }

    private DatasetVersionVO current(String period, Long versionId, Long tenantId) {
        requireCurrent(period, versionId, tenantId);
        return datasets.version(versionId, tenantId);
    }

    private static List<Long> normalizeResultIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        if (ids.stream().anyMatch(id -> id == null || id <= 0)
                || ids.stream().distinct().count() != ids.size()) {
            throw new IllegalArgumentException("metric result ids must be positive and distinct");
        }
        return List.copyOf(ids);
    }

    private void requireCurrent(String period, Long versionId, Long tenantId) {
        boolean available = datasets.periods(tenantId).items().stream().filter(item -> item.period().equals(period))
                .flatMap(item -> item.versions().stream())
                .anyMatch(version -> version.id() != null && version.id().equals(versionId)
                        && version.rowCount() != null && version.rowCount() > 0 && version.asOf() != null
                        && YearMonth.from(version.asOf()).toString().equals(period));
        if (!available) throw new IllegalArgumentException("select a published business month and its current data version");
    }

    private static <T> List<T> empty(List<T> value) {
        return value == null ? List.of() : value;
    }
}

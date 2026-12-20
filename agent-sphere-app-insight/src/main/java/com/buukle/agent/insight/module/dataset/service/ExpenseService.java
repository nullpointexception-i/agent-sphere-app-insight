package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.ExpenseGroup;
import com.buukle.agent.insight.module.dataset.dto.ExpenseRow;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.mapper.ExpenseMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ExpenseService {
    private final ExpenseMapper ledger;

    public static Source source(DatasetVersionVO release, String table) {
        return release.sources().stream().filter(item -> table.equals(item.tableType())).findFirst().orElse(null);
    }

    public Map<String, BigDecimal> amounts(Long tenant, DatasetVersionVO release, String table) {
        var amounts = new HashMap<String, BigDecimal>();
        for (var total : totals(tenant, release, table)) amounts.put(total.category(), total.amount());
        return amounts;
    }

    public List<ExpenseGroup> groups(Long tenant, DatasetVersionVO release, String table) {
        return totals(tenant, release, table).stream()
                .map(total -> new ExpenseGroup(total.category(), total.rowCount(), total.amount()))
                .toList();
    }

    public record Page(long total, List<ExpenseRow> rows) {}

    public Page rows(Long tenant, DatasetVersionVO release, String table, String component,
                     BigDecimal expected, long offset, int size) {
        var total = totals(tenant, release, table).stream().filter(item -> component.equals(item.category())
                && item.amount().compareTo(expected) == 0).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("ledger does not match frozen amount"));
        return new Page(total.rowCount(), ledger.rows(tenant, source(release, table).id(), release.asOf(),
                table, component, offset, size));
    }

    private List<ExpenseMapper.Total> totals(Long tenant, DatasetVersionVO release, String table) {
        var source = source(release, table);
        if (source == null) return List.of();
        var totals = ledger.totals(tenant, source.id(), release.asOf(), table);
        if (totals.stream().mapToLong(ExpenseMapper.Total::rowCount).sum() != source.rowCount()
                || totals.stream().anyMatch(total -> total.category() == null || total.amount() == null)) {
            return List.of();
        }
        return totals;
    }
}

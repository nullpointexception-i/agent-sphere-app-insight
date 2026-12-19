package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.ExpenseCategory;
import com.buukle.agent.insight.module.dataset.dto.ExpenseGroup;
import com.buukle.agent.insight.module.dataset.dto.ExpenseRow;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/** Exposes only actual variable-cost accounts, never management or service rows. */
@Service
@RequiredArgsConstructor
public class ExpenseGroupingService {
    public static final String EXPENSE_CATEGORY = ExpenseCategory.CATEGORY;
    private final ExpenseService expenses;

    public Long sourceId(Long tenant, DatasetVersionVO release) {
        Source source = ExpenseService.source(release, MonthlyReleaseService.EXPENSE);
        return source == null ? null : source.id();
    }

    public List<String> dimensions(Long tenant, DatasetVersionVO release) {
        var groups = groups(tenant, release, EXPENSE_CATEGORY);
        return groups.isEmpty() ? List.of() : List.of(EXPENSE_CATEGORY);
    }

    public List<ExpenseGroup> groups(Long tenant, DatasetVersionVO release, String dimension) {
        if (!EXPENSE_CATEGORY.equals(dimension)) throw new IllegalArgumentException("invalid expense dimension");
        Long source = sourceId(tenant, release);
        if (source == null) return List.of();
        var groups = expenses.groups(tenant, release, MonthlyReleaseService.EXPENSE).stream()
                .filter(group -> StringUtils.hasText(group.category()) && ExpenseCategory.VARIABLE.contains(group.category())
                        && group.amount() != null && group.rowCount() > 0)
                .toList();
        // An absent account is missing input, not an implicit zero or a partial composition.
        return groups.size() == ExpenseCategory.VARIABLE.size() ? groups : List.of();
    }

    public List<ExpenseRow> rows(Long tenant, DatasetVersionVO release, String dimension, String key,
                                  java.math.BigDecimal expected, long offset, int size) {
        if (!EXPENSE_CATEGORY.equals(dimension) || !ExpenseCategory.VARIABLE.contains(key)) {
            throw new IllegalArgumentException("invalid expense group");
        }
        if (sourceId(tenant, release) == null) throw new IllegalArgumentException("expense version not selected");
        return expenses.rows(tenant, release, MonthlyReleaseService.EXPENSE, key, expected, offset, size).rows();
    }

    public long rowCount(Long tenant, DatasetVersionVO release, String key) {
        var group = groups(tenant, release, EXPENSE_CATEGORY).stream()
                .filter(item -> key.equals(item.category())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("expense group unavailable"));
        return group.rowCount();
    }
}

package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CostExpenseRankingTest {

    @Test
    void acceptsOnlySupportedCostAndExpenseRankingCombinations() {
        assertDoesNotThrow(() -> CostRanking.validate(
                List.of(new CostRanking("DIRECT_COST", "product_code", 5)), List.of("product_code")));
        assertDoesNotThrow(() -> ExpenseRanking.validate(
                List.of(new ExpenseRanking("VARIABLE_COST", "expense_category", 6)),
                List.of("expense_category")));
    }

    @Test
    void rejectsMissingDimensionsDuplicateRulesAndLimits() {
        List<String> products = List.of("product_code");
        assertThrows(IllegalArgumentException.class, () -> CostRanking.validate(
                List.of(new CostRanking("DIRECT_COST", "sales_channel", 5)), products));
        assertThrows(IllegalArgumentException.class, () -> CostRanking.validate(
                List.of(new CostRanking("VARIABLE_COST", "product_code", 5)), products));
        assertThrows(IllegalArgumentException.class, () -> CostRanking.validate(
                List.of(new CostRanking("DIRECT_COST", "product_code", 21)), products));
        assertThrows(IllegalArgumentException.class, () -> CostRanking.validate(
                List.of(new CostRanking("DIRECT_COST", "product_code", 5),
                        new CostRanking("DIRECT_COST", "product_code", 3)), products));
        assertThrows(IllegalArgumentException.class, () -> ExpenseRanking.validate(
                List.of(new ExpenseRanking("DIRECT_COST", "expense_category", 6)),
                List.of("expense_category")));
    }
}

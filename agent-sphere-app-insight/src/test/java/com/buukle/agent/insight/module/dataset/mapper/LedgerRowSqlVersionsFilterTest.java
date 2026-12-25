package com.buukle.agent.insight.module.dataset.mapper;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Frozen-version aggregate SQL keeps filters parameterized with a resolved operator. */
class LedgerRowSqlVersionsFilterTest {

    private Map<String, Object> params() {
        Map<String, Object> params = new HashMap<>();
        params.put("tenant", 1L);
        params.put("versionIds", java.util.List.of(55L));
        params.put("field", "费用_元");
        params.put("groupField", "产线编码");
        params.put("valueField", "费用_元");
        params.put("leftField", "实际");
        params.put("rightField", "预测");
        params.put("versionId", 55L);
        return params;
    }

    @Test
    void noFilterColumnMeansNoFilterClause() {
        assertThat(LedgerRowSql.aggregateVersions(params())).doesNotContain("filterColumn");
        assertThat(LedgerRowSql.groupSumVersions(params())).doesNotContain("filterColumn");
        assertThat(LedgerRowSql.groupAbsDiffVersions(params())).doesNotContain("filterColumn");
        assertThat(LedgerRowSql.rowsByVersion(params())).doesNotContain("filterColumn");
    }

    @Test
    void declaredFilterBindsColumnAndValueWithResolvedOperator() {
        Map<String, Object> params = params();
        params.put("filterColumn", "能源类型");
        params.put("filterValue", "电");
        for (String sql : new String[]{
                LedgerRowSql.aggregateVersions(params), LedgerRowSql.groupSumVersions(params),
                LedgerRowSql.groupAbsDiffVersions(params), LedgerRowSql.rowsByVersion(params)}) {
            assertThat(sql).contains("r.data ->> #{filterColumn} = #{filterValue}");
            assertThat(sql).doesNotContain("EQ");
        }
    }
}

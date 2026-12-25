package com.buukle.agent.insight.module.dataset.mapper;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.SelectProvider;

import com.buukle.agent.insight.module.dataset.dto.LedgerHeatCell;
import com.buukle.agent.insight.module.dataset.dto.LedgerProductRow;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Parameterized JSONB aggregates over the published ledger rows of one sheet. */
@Mapper
public interface LedgerRowMapper {

    @SelectProvider(type = LedgerRowSql.class, method = "aggregate")
    LedgerAggregate aggregate(@Param("tenant") Long tenant, @Param("sheet") String sheet,
                              @Param("field") String field, @Param("monthColumn") String monthColumn,
                              @Param("period") String period, @Param("filterColumn") String filterColumn,
                              @Param("filterOp") String filterOp, @Param("filterValue") String filterValue);

    @SelectProvider(type = LedgerRowSql.class, method = "aggregateMonths")
    LedgerAggregate aggregateMonths(@Param("tenant") Long tenant, @Param("sheet") String sheet,
                                    @Param("field") String field, @Param("monthColumn") String monthColumn,
                                    @Param("months") List<String> months, @Param("filterColumn") String filterColumn,
                                    @Param("filterOp") String filterOp, @Param("filterValue") String filterValue);

    /** Ratio matrix grouped by two dimensions (row x column) for one business month. */
    @SelectProvider(type = LedgerRowSql.class, method = "groupMatrix")
    List<LedgerHeatCell> groupMatrix(@Param("tenant") Long tenant, @Param("sheet") String sheet,
                                     @Param("rowField") String rowField, @Param("colField") String colField,
                                     @Param("numField") String numField, @Param("denField") String denField,
                                     @Param("monthColumn") String monthColumn, @Param("period") String period);

    /** Product x customer gross-margin ratio for the sign-off month (order join). */
    @SelectProvider(type = LedgerRowSql.class, method = "customerProductMargin")
    List<LedgerHeatCell> customerProductMargin(@Param("tenant") Long tenant, @Param("period") String period);

    /** Per-product quantity/revenue/cost sums of the order-contribution sheet for a month. */
    @SelectProvider(type = LedgerRowSql.class, method = "productBridge")
    List<LedgerProductRow> productBridge(@Param("tenant") Long tenant, @Param("period") String period);

    /** Sum of a numeric field grouped by a dimension column for one business month. */
    @SelectProvider(type = LedgerRowSql.class, method = "groupSum")
    List<com.buukle.agent.insight.module.dataset.dto.LedgerGroup> groupSum(
            @Param("tenant") Long tenant, @Param("sheet") String sheet,
            @Param("groupField") String groupField, @Param("valueField") String valueField,
            @Param("monthColumn") String monthColumn, @Param("period") String period);

    /** Row count of a dimension column for one business month (e.g. trial batches). */
    @SelectProvider(type = LedgerRowSql.class, method = "groupCount")
    List<com.buukle.agent.insight.module.dataset.dto.LedgerGroup> groupCount(
            @Param("tenant") Long tenant, @Param("sheet") String sheet,
            @Param("groupField") String groupField,
            @Param("monthColumn") String monthColumn, @Param("period") String period);

    /** Raw published rows of one sheet for a business month, as JSON text. */
    @SelectProvider(type = LedgerRowSql.class, method = "drillRows")
    List<String> drillRows(@Param("tenant") Long tenant, @Param("sheet") String sheet,
                           @Param("monthColumn") String monthColumn, @Param("period") String period,
                           @Param("filterColumn") String filterColumn, @Param("filterOp") String filterOp,
                           @Param("filterValue") String filterValue);

    /** Raw published rows of one sheet for a month, restricted by a joined-sheet column filter. */
    @SelectProvider(type = LedgerRowSql.class, method = "drillRowsJoined")
    List<String> drillRowsJoined(@Param("tenant") Long tenant, @Param("sheet") String sheet,
                                 @Param("monthColumn") String monthColumn, @Param("period") String period,
                                 @Param("filterColumn") String filterColumn, @Param("filterOp") String filterOp,
                                 @Param("filterValue") String filterValue, @Param("joinSheet") String joinSheet,
                                 @Param("joinOn") String joinOn, @Param("joinFilterColumn") String joinFilterColumn,
                                 @Param("joinFilterValue") String joinFilterValue);

    /** Per-customer margin / channel-fulfilment fee / order contribution for the sign-off month. */
    @SelectProvider(type = LedgerRowSql.class, method = "customerContribution")
    List<com.buukle.agent.insight.module.dataset.dto.LedgerContribRow> customerContribution(
            @Param("tenant") Long tenant, @Param("period") String period);

    /** Per-customer signed net revenue for the sign-off month (order join). */
    @SelectProvider(type = LedgerRowSql.class, method = "customerRevenue")
    List<com.buukle.agent.insight.module.dataset.dto.LedgerGroup> customerRevenue(
            @Param("tenant") Long tenant, @Param("period") String period);

    @SelectProvider(type = LedgerRowSql.class, method = "maxRatio")
    BigDecimal maxRatio(@Param("tenant") Long tenant, @Param("sheet") String sheet,
                        @Param("numField") String numField, @Param("denField") String denField,
                        @Param("monthColumn") String monthColumn, @Param("period") String period);

    @SelectProvider(type = LedgerRowSql.class, method = "aggregateVersions")
    LedgerAggregate aggregateVersions(@Param("tenant") Long tenant,
                                      @Param("versionIds") List<Long> versionIds,
                                      @Param("field") String field,
                                      @Param("filterColumn") String filterColumn,
                                      @Param("filterValue") String filterValue);

    @SelectProvider(type = LedgerRowSql.class, method = "groupSumVersions")
    List<com.buukle.agent.insight.module.dataset.dto.LedgerGroup> groupSumVersions(
            @Param("tenant") Long tenant, @Param("versionIds") List<Long> versionIds,
            @Param("groupField") String groupField, @Param("valueField") String valueField,
            @Param("filterColumn") String filterColumn, @Param("filterValue") String filterValue);

    @SelectProvider(type = LedgerRowSql.class, method = "groupAbsDiffVersions")
    List<com.buukle.agent.insight.module.dataset.dto.LedgerGroup> groupAbsDiffVersions(
            @Param("tenant") Long tenant, @Param("versionIds") List<Long> versionIds,
            @Param("groupField") String groupField, @Param("leftField") String leftField,
            @Param("rightField") String rightField,
            @Param("filterColumn") String filterColumn, @Param("filterValue") String filterValue);

    @SelectProvider(type = LedgerRowSql.class, method = "rowsByVersion")
    List<String> rowsByVersion(@Param("tenant") Long tenant, @Param("versionId") Long versionId,
                               @Param("filterColumn") String filterColumn,
                               @Param("filterValue") String filterValue);
}

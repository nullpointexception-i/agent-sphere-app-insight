package com.buukle.agent.insight.module.dataset.mapper;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.dto.LedgerHeatCell;
import com.buukle.agent.insight.module.dataset.dto.LedgerMilestoneRow;
import com.buukle.agent.insight.module.dataset.dto.LedgerMonthStock;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.SelectProvider;

import java.math.BigDecimal;
import java.util.List;

/**
 * Cross-table aggregates for the order/delivery metric family.
 *
 * <p>These join the published order, delivery and work-order rows by their business keys to
 * attribute sign-off to promise months and completion months. Statements are parameterized;
 * no model-generated SQL is involved.</p>
 */
@Mapper
public interface LedgerJoinMapper {

    /** rowCount = due lines, sum = lines met (cumulative sign-off by promise >= quantity). */
    @SelectProvider(type = LedgerJoinSql.class, method = "dueLineOtif")
    LedgerAggregate dueLineOtif(@Param("tenant") Long tenant, @Param("period") String period);

    /** rowCount = signed deliveries, sum = on-time deliveries (sign <= promise). */
    @SelectProvider(type = LedgerJoinSql.class, method = "signOtd")
    LedgerAggregate signOtd(@Param("tenant") Long tenant, @Param("period") String period);

    /** rowCount = due orders, sum = fully met orders (latest promise month). */
    @SelectProvider(type = LedgerJoinSql.class, method = "dueOrderOtif")
    LedgerAggregate dueOrderOtif(@Param("tenant") Long tenant, @Param("period") String period);

    @SelectProvider(type = LedgerJoinSql.class, method = "overdueUnsignedQty")
    BigDecimal overdueUnsignedQty(@Param("tenant") Long tenant, @Param("period") String period,
                                  @Param("monthEnd") String monthEnd);

    @SelectProvider(type = LedgerJoinSql.class, method = "distinctSignedOrders")
    Long distinctSignedOrders(@Param("tenant") Long tenant, @Param("period") String period);

    @SelectProvider(type = LedgerJoinSql.class, method = "reworkLabor")
    BigDecimal reworkLabor(@Param("tenant") Long tenant, @Param("period") String period);

    /** Per-equipment OEE rows sorted by efficiency ascending; drill = prefix-equipment. */
    @SelectProvider(type = LedgerJoinSql.class, method = "oeeRows")
    List<LedgerMilestoneRow> oeeRows(@Param("tenant") Long tenant, @Param("period") String period,
                                     @Param("drillPrefix") String drillPrefix);

    /** Per-process capacity usage rows in line/assembly-first order; drill = prefix-line-a/q. */
    @SelectProvider(type = LedgerJoinSql.class, method = "capacityRows")
    List<LedgerMilestoneRow> capacityRows(@Param("tenant") Long tenant, @Param("period") String period,
                                          @Param("drillPrefix") String drillPrefix);

    /** Per-line labor efficiency rows (standard vs actual hours); drill = prefix-line. */
    @SelectProvider(type = LedgerJoinSql.class, method = "efficiencyRows")
    List<LedgerMilestoneRow> efficiencyRows(@Param("tenant") Long tenant, @Param("period") String period,
                                            @Param("drillPrefix") String drillPrefix);

    /** Line x abnormal-type hours matrix for the occurrence month (work-order join). */
    @SelectProvider(type = LedgerJoinSql.class, method = "abnormalMatrix")
    List<LedgerHeatCell> abnormalMatrix(@Param("tenant") Long tenant, @Param("period") String period);

    /** Per-supplier on-time-in-full rows (met/due line counts); drill = prefix-supplier. */
    @SelectProvider(type = LedgerJoinSql.class, method = "supplierOtifRows")
    List<LedgerMilestoneRow> supplierOtifRows(@Param("tenant") Long tenant, @Param("period") String period,
                                             @Param("drillPrefix") String drillPrefix);

    /** Per-supplier price variance rows (affected/total line counts, amount); drill = prefix-supplier. */
    @SelectProvider(type = LedgerJoinSql.class, method = "supplierPriceDiffRows")
    List<LedgerMilestoneRow> supplierPriceDiffRows(@Param("tenant") Long tenant, @Param("period") String period,
                                                  @Param("drillPrefix") String drillPrefix);

    /** Per-customer claim share of original after-sales fee; drill = prefix-customer. */
    @SelectProvider(type = LedgerJoinSql.class, method = "customerClaimShare")
    List<LedgerMilestoneRow> customerClaimShare(@Param("tenant") Long tenant, @Param("period") String period,
                                                @Param("drillPrefix") String drillPrefix);

    /** Per-product first-pass yield rows, lowest rate first; drill = prefix-product. */
    @SelectProvider(type = LedgerJoinSql.class, method = "productFpyRows")
    List<LedgerMilestoneRow> productFpyRows(@Param("tenant") Long tenant, @Param("period") String period,
                                            @Param("drillPrefix") String drillPrefix);

    /** Per-month inventory total and slow subset over the given month spine (yuan). */
    @SelectProvider(type = LedgerJoinSql.class, method = "monthlyStock")
    List<LedgerMonthStock> monthlyStock(@Param("tenant") Long tenant, @Param("months") List<String> months);

    /** Per-product ordered vs on-time signed quantity rows; drill = prefix-product. */
    @SelectProvider(type = LedgerJoinSql.class, method = "signRows")
    List<LedgerMilestoneRow> signRows(@Param("tenant") Long tenant, @Param("period") String period,
                                      @Param("drillPrefix") String drillPrefix);

    /** Per-product release-plan rows (plan/actual dates, on-time flag); drill = prefix-index. */
    @SelectProvider(type = LedgerJoinSql.class, method = "rdPlanRows")
    List<LedgerMilestoneRow> rdPlanRows(@Param("tenant") Long tenant, @Param("period") String period,
                                        @Param("drillPrefix") String drillPrefix);

    /** Process with the highest demand/available ratio for the month. */
    @SelectProvider(type = LedgerJoinSql.class, method = "bottleneckProcess")
    String bottleneckProcess(@Param("tenant") Long tenant, @Param("period") String period);
}

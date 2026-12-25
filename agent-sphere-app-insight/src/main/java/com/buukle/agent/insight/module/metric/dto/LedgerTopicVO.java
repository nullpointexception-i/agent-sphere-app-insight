package com.buukle.agent.insight.module.metric.dto;

import com.buukle.agent.insight.module.dataset.dto.LedgerBridgeStep;
import com.buukle.agent.insight.module.dataset.dto.LedgerContribRow;
import com.buukle.agent.insight.module.dataset.dto.LedgerGroup;
import com.buukle.agent.insight.module.dataset.dto.LedgerHeatCell;
import com.buukle.agent.insight.module.dataset.dto.LedgerMilestoneRow;

import java.math.BigDecimal;
import java.util.List;

/** One topic analysis tab rendered from frozen snapshots and grouped mart rows. */
public record LedgerTopicVO(String key, String name, List<Kpi> kpis, List<Kpi> minis, List<Chart> charts) {
    public record Kpi(String code, String name, BigDecimal value, String unit, String status,
                      BigDecimal priorValue, String direction, String drill,
                      String basisKind, BigDecimal basisA, BigDecimal basisB, String basisName,
                      BigDecimal basisC) {
    }
    /** Typed chart payload; only the fields relevant to the type are populated. */
    public record Chart(String type, String title, String drill, String drillPrefix,
                        List<LedgerGroup> groups, List<LedgerGroup> priorGroups,
                        List<LedgerHeatCell> matrix, List<LedgerBridgeStep> bridge,
                        List<LedgerContribRow> contrib, List<LedgerMilestoneRow> milestones,
                        String note, List<String> groupDrills, String unit, List<String> colors,
                        boolean wide) {
    }
}

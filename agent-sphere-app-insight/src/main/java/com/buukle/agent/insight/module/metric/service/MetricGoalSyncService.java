package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetRow;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.metric.MetricGoalDirection;
import com.buukle.agent.insight.module.metric.entity.MetricGoal;
import com.buukle.agent.insight.module.metric.mapper.MetricGoalMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Synchronizes formal goals from the landed monthly-goal ledger table on publish.
 *
 * <p>Goals carried by the ledger are approved with their stated direction. A goal already
 * approved from another source with a different target is reported as a conflict instead of
 * being silently overwritten, so the user can reconcile versions.</p>
 */
@Service
public class MetricGoalSyncService {

    private static final String GOAL_ENTITY = "monthly_goal";
    private static final String LEDGER_SOURCE = "月度目标";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String COLUMN_METRIC = "指标编码";
    private static final String COLUMN_NAME = "名称";
    private static final String COLUMN_UNIT = "单位";
    private static final String COLUMN_TARGET = "目标值";
    private static final String COLUMN_DIRECTION = "方向";

    private final DatasetMapper datasetMapper;
    private final DatasetVersionMapper versionMapper;
    private final DatasetRowMapper rowMapper;
    private final MetricGoalMapper goalMapper;
    private final ObjectMapper json;

    public MetricGoalSyncService(DatasetMapper datasetMapper, DatasetVersionMapper versionMapper,
                                 DatasetRowMapper rowMapper, MetricGoalMapper goalMapper, ObjectMapper json) {
        this.datasetMapper = datasetMapper;
        this.versionMapper = versionMapper;
        this.rowMapper = rowMapper;
        this.goalMapper = goalMapper;
        this.json = json;
    }

    /** Returns metric codes whose ledger goal conflicts with another approved source. */
    @Transactional
    public List<String> sync(Long tenantId, String period, Long userId, String username) {
        if (tenantId == null || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant and period are required");
        }
        LocalDate asOf = YearMonth.parse(period).atDay(1);
        List<Dataset> datasets = datasetMapper.selectList(Wrappers.<Dataset>lambdaQuery()
                .eq(Dataset::getTenantId, tenantId).eq(Dataset::getEntity, GOAL_ENTITY)
                .eq(Dataset::getDeleteFlag, false));
        if (datasets.isEmpty()) {
            return List.of();
        }
        List<Long> datasetIds = datasets.stream().map(Dataset::getId).toList();
        DatasetVersion version = versionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getTenantId, tenantId).in(DatasetVersion::getDatasetId, datasetIds)
                .eq(DatasetVersion::getAsOf, asOf).eq(DatasetVersion::getDeleteFlag, false)
                .orderByDesc(DatasetVersion::getId).last("LIMIT 1"));
        if (version == null) {
            return List.of();
        }
        List<DatasetRow> rows = rowMapper.selectList(Wrappers.<DatasetRow>lambdaQuery()
                .eq(DatasetRow::getTenantId, tenantId).eq(DatasetRow::getDatasetVersionId, version.getId())
                .eq(DatasetRow::getDeleteFlag, false).orderByAsc(DatasetRow::getRowNo));
        List<String> conflicts = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (DatasetRow row : rows) {
            Map<String, String> data = read(row.getData());
            String metricCode = trim(data.get(COLUMN_METRIC));
            String targetRaw = trim(data.get(COLUMN_TARGET));
            if (!StringUtils.hasText(metricCode) || !StringUtils.hasText(targetRaw)) {
                continue;
            }
            BigDecimal target;
            try {
                target = new BigDecimal(targetRaw);
            } catch (NumberFormatException e) {
                continue;
            }
            String direction = MetricGoalDirection.normalize(data.get(COLUMN_DIRECTION));
            String unit = trim(data.get(COLUMN_UNIT));
            if (conflictsWithOtherSource(tenantId, metricCode, period, target)) {
                conflicts.add(metricCode);
                continue;
            }
            upsert(tenantId, metricCode, period, target, direction, unit, userId, username, now);
        }
        return conflicts;
    }

    private boolean conflictsWithOtherSource(Long tenantId, String metricCode, String period, BigDecimal target) {
        List<MetricGoal> others = goalMapper.selectList(Wrappers.<MetricGoal>lambdaQuery()
                .eq(MetricGoal::getTenantId, tenantId).eq(MetricGoal::getMetricCode, metricCode)
                .eq(MetricGoal::getPeriod, period).eq(MetricGoal::getStatus, STATUS_APPROVED)
                .ne(MetricGoal::getSource, LEDGER_SOURCE).eq(MetricGoal::getDeleteFlag, false));
        return others.stream().anyMatch(goal -> goal.getTargetValue() != null
                && goal.getTargetValue().compareTo(target) != 0);
    }

    private void upsert(Long tenantId, String metricCode, String period, BigDecimal target,
                        String direction, String unit, Long userId, String username, LocalDateTime now) {
        MetricGoal goal = goalMapper.selectOne(Wrappers.<MetricGoal>lambdaQuery()
                .eq(MetricGoal::getTenantId, tenantId).eq(MetricGoal::getMetricCode, metricCode)
                .eq(MetricGoal::getPeriod, period).eq(MetricGoal::getSource, LEDGER_SOURCE)
                .eq(MetricGoal::getDeleteFlag, false).orderByDesc(MetricGoal::getId).last("LIMIT 1"));
        if (goal == null) {
            goal = new MetricGoal();
            goal.setTenantId(tenantId);
            goal.setMetricCode(metricCode);
            goal.setPeriod(period);
            goal.setSource(LEDGER_SOURCE);
            goal.setStatus(STATUS_APPROVED);
            goal.setDeleteFlag(false);
            goal.setCreatedBy(userId);
            goal.setCreatedByName(username);
            goal.setCreatedAt(now);
        }
        goal.setTargetValue(target);
        goal.setDirection(direction);
        goal.setUnit(unit);
        goal.setApprovedBy(userId);
        goal.setApprovedAt(now);
        goal.setUpdatedAt(now);
        if (goal.getId() == null) {
            goalMapper.insert(goal);
        } else {
            goalMapper.updateById(goal);
        }
    }

    private Map<String, String> read(String data) {
        if (!StringUtils.hasText(data)) {
            return Collections.emptyMap();
        }
        try {
            return json.readValue(data, new TypeReference<Map<String, String>>() {});
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}

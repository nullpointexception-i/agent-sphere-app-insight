package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.metric.MetricGoalDirection;
import com.buukle.agent.insight.module.metric.dto.MetricGoalCreateDTO;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.module.metric.entity.MetricGoal;
import com.buukle.agent.insight.module.metric.mapper.MetricGoalMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Creates and approves metric goals for a period. */
@Service
public class MetricGoalService {

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_APPROVED = "APPROVED";

    private final MetricGoalMapper mapper;

    public MetricGoalService(MetricGoalMapper mapper) {
        this.mapper = mapper;
    }

    public List<MetricGoalVO> list(Long tenantId, String period, String metricCode) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return mapper.selectList(Wrappers.<MetricGoal>lambdaQuery()
                        .eq(MetricGoal::getTenantId, tenantId)
                        .eq(MetricGoal::getDeleteFlag, false)
                        .eq(StringUtils.hasText(period), MetricGoal::getPeriod, period)
                        .eq(StringUtils.hasText(metricCode), MetricGoal::getMetricCode, metricCode)
                        .orderByDesc(MetricGoal::getId))
                .stream()
                .map(MetricGoalService::toVO)
                .toList();
    }

    /** Resolve only approved tenant goals for a report fact. */
    public List<MetricGoalVO> approved(Long tenantId, String metricCode, String period) {
        if (tenantId == null || !StringUtils.hasText(metricCode) || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant, metricCode and period are required");
        }
        return mapper.selectList(Wrappers.<MetricGoal>lambdaQuery()
                        .eq(MetricGoal::getTenantId, tenantId)
                        .eq(MetricGoal::getMetricCode, metricCode)
                        .eq(MetricGoal::getPeriod, period)
                        .eq(MetricGoal::getStatus, STATUS_APPROVED)
                        .eq(MetricGoal::getDeleteFlag, false)
                        .orderByDesc(MetricGoal::getId))
                .stream()
                .map(MetricGoalService::toVO)
                .toList();
    }

    @Transactional
    public MetricGoalVO create(MetricGoalCreateDTO request, Long tenantId,
                               Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.metricCode())
                || !StringUtils.hasText(request.period())
                || request.targetValue() == null) {
            throw new IllegalArgumentException("metricCode, period and targetValue are required");
        }
        MetricGoal goal = new MetricGoal();
        goal.setTenantId(tenantId);
        goal.setMetricCode(request.metricCode().trim());
        goal.setPeriod(request.period().trim());
        goal.setDepartment(request.department());
        goal.setTargetValue(request.targetValue());
        goal.setUnit(request.unit());
        goal.setSource(request.source());
        goal.setDirection(MetricGoalDirection.normalize(request.direction()));
        goal.setStatus(STATUS_DRAFT);
        goal.setDeleteFlag(false);
        goal.setCreatedBy(userId);
        goal.setCreatedByName(username);
        goal.setCreatedAt(LocalDateTime.now());
        mapper.insert(goal);
        return toVO(goal);
    }

    @Transactional
    public MetricGoalVO approve(Long id, Long tenantId, Long userId) {
        MetricGoal goal = mapper.selectOne(Wrappers.<MetricGoal>lambdaQuery()
                .eq(MetricGoal::getId, id)
                .eq(MetricGoal::getTenantId, tenantId)
                .eq(MetricGoal::getDeleteFlag, false));
        if (goal == null) {
            throw new IllegalArgumentException("metric goal not found");
        }
        goal.setStatus(STATUS_APPROVED);
        goal.setApprovedBy(userId);
        goal.setApprovedAt(LocalDateTime.now());
        goal.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(goal);
        return toVO(goal);
    }

    private static MetricGoalVO toVO(MetricGoal goal) {
        return new MetricGoalVO(goal.getId(), goal.getMetricCode(), goal.getPeriod(),
                goal.getDepartment(), goal.getTargetValue(), goal.getUnit(),
                goal.getSource(), goal.getDirection(), goal.getStatus(), goal.getApprovedAt());
    }
}

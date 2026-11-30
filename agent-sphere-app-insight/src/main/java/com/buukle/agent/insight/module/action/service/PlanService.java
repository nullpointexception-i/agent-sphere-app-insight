package com.buukle.agent.insight.module.action.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.PlanCreateDTO;
import com.buukle.agent.insight.module.action.dto.PlanFeedbackDTO;
import com.buukle.agent.insight.module.action.dto.PlanVO;
import com.buukle.agent.insight.module.action.entity.ActionItem;
import com.buukle.agent.insight.module.action.entity.Plan;
import com.buukle.agent.insight.module.action.mapper.ActionMapper;
import com.buukle.agent.insight.module.action.mapper.PlanMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Business plans with target, owner and measure. */
@Service
public class PlanService {

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_REVIEWED = "REVIEWED";
    private static final int LIST_LIMIT = 100;

    private final PlanMapper mapper;
    private final ActionMapper actionMapper;

    public PlanService(PlanMapper mapper, ActionMapper actionMapper) {
        this.mapper = mapper;
        this.actionMapper = actionMapper;
    }

    @Transactional
    public PlanVO create(PlanCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.title()) || tenantId == null) {
            throw new IllegalArgumentException("title and tenant are required");
        }
        Plan plan = new Plan();
        plan.setTenantId(tenantId);
        plan.setTitle(request.title().trim());
        plan.setFindingId(request.findingId());
        plan.setOwner(request.owner());
        plan.setPeriod(request.period());
        plan.setStatus(STATUS_DRAFT);
        plan.setTarget(request.target());
        plan.setMeasure(request.measure());
        plan.setDeleteFlag(false);
        plan.setCreatedBy(userId);
        plan.setCreatedByName(username);
        plan.setCreatedAt(LocalDateTime.now());
        mapper.insert(plan);
        if (plan.getFindingId() != null) {
            actionMapper.update(null, Wrappers.<ActionItem>lambdaUpdate()
                    .eq(ActionItem::getTenantId, tenantId)
                    .eq(ActionItem::getFindingId, plan.getFindingId())
                    .isNull(ActionItem::getPlanId)
                    .set(ActionItem::getPlanId, plan.getId()));
        }
        return toVO(plan);
    }

    public List<PlanVO> list(Long tenantId) {
        return list(tenantId, null);
    }

    public List<PlanVO> list(Long tenantId, Long findingId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return mapper.selectList(Wrappers.<Plan>lambdaQuery()
                        .eq(Plan::getTenantId, tenantId)
                        .eq(Plan::getDeleteFlag, false)
                        .eq(findingId != null, Plan::getFindingId, findingId)
                        .orderByDesc(Plan::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(PlanService::toVO)
                .toList();
    }

    @Transactional
    public PlanVO feedback(Long id, PlanFeedbackDTO request, Long tenantId) {
        if (id == null || request == null || !StringUtils.hasText(request.actual())
                || tenantId == null) {
            throw new IllegalArgumentException("actual and tenant are required");
        }
        Plan plan = mapper.selectOne(Wrappers.<Plan>lambdaQuery()
                .eq(Plan::getId, id)
                .eq(Plan::getTenantId, tenantId)
                .eq(Plan::getDeleteFlag, false));
        if (plan == null) {
            throw new IllegalArgumentException("plan not found");
        }
        plan.setActual(request.actual().trim());
        plan.setFeedbackNote(request.note());
        plan.setFeedbackAt(LocalDateTime.now());
        plan.setStatus(STATUS_REVIEWED);
        plan.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(plan);
        return toVO(plan);
    }

    private static PlanVO toVO(Plan plan) {
        return new PlanVO(plan.getId(), plan.getTitle(), plan.getFindingId(), plan.getOwner(),
                plan.getPeriod(), plan.getStatus(), plan.getTarget(), plan.getMeasure(),
                plan.getActual(), plan.getFeedbackNote(), plan.getFeedbackAt(),
                plan.getCreatedAt());
    }
}

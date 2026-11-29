package com.buukle.agent.insight.module.action.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.PlanCreateDTO;
import com.buukle.agent.insight.module.action.dto.PlanVO;
import com.buukle.agent.insight.module.action.entity.Plan;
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
    private static final int LIST_LIMIT = 100;

    private final PlanMapper mapper;

    public PlanService(PlanMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public PlanVO create(PlanCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.title()) || tenantId == null) {
            throw new IllegalArgumentException("title and tenant are required");
        }
        Plan plan = new Plan();
        plan.setTenantId(tenantId);
        plan.setTitle(request.title().trim());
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
        return toVO(plan);
    }

    public List<PlanVO> list(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return mapper.selectList(Wrappers.<Plan>lambdaQuery()
                        .eq(Plan::getTenantId, tenantId)
                        .eq(Plan::getDeleteFlag, false)
                        .orderByDesc(Plan::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(PlanService::toVO)
                .toList();
    }

    private static PlanVO toVO(Plan plan) {
        return new PlanVO(plan.getId(), plan.getTitle(), plan.getOwner(), plan.getPeriod(),
                plan.getStatus(), plan.getTarget(), plan.getMeasure(), plan.getCreatedAt());
    }
}

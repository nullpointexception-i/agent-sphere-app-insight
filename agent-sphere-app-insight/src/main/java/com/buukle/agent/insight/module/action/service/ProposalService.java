package com.buukle.agent.insight.module.action.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.ProposalCreateDTO;
import com.buukle.agent.insight.module.action.dto.ProposalVO;
import com.buukle.agent.insight.module.action.entity.Proposal;
import com.buukle.agent.insight.module.action.mapper.ProposalMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Business proposals linked to findings or scenarios. */
@Service
public class ProposalService {

    private static final String STATUS_DRAFT = "DRAFT";
    private static final int LIST_LIMIT = 100;

    private final ProposalMapper mapper;

    public ProposalService(ProposalMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public ProposalVO create(ProposalCreateDTO request, Long tenantId,
                             Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.title()) || tenantId == null) {
            throw new IllegalArgumentException("title and tenant are required");
        }
        Proposal proposal = new Proposal();
        proposal.setTenantId(tenantId);
        proposal.setTitle(request.title().trim());
        proposal.setFindingId(request.findingId());
        proposal.setScenarioId(request.scenarioId());
        proposal.setOwner(request.owner());
        proposal.setSummary(request.summary());
        proposal.setStatus(STATUS_DRAFT);
        proposal.setDueDate(request.dueDate());
        proposal.setDeleteFlag(false);
        proposal.setCreatedBy(userId);
        proposal.setCreatedByName(username);
        proposal.setCreatedAt(LocalDateTime.now());
        mapper.insert(proposal);
        return toVO(proposal);
    }

    public List<ProposalVO> list(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return mapper.selectList(Wrappers.<Proposal>lambdaQuery()
                        .eq(Proposal::getTenantId, tenantId)
                        .eq(Proposal::getDeleteFlag, false)
                        .orderByDesc(Proposal::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(ProposalService::toVO)
                .toList();
    }

    private static ProposalVO toVO(Proposal proposal) {
        return new ProposalVO(proposal.getId(), proposal.getTitle(), proposal.getFindingId(),
                proposal.getScenarioId(), proposal.getOwner(), proposal.getSummary(),
                proposal.getStatus(), proposal.getDueDate(), proposal.getCreatedAt());
    }
}

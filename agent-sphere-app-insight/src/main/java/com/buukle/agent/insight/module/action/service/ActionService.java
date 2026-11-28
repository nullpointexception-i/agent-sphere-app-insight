package com.buukle.agent.insight.module.action.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.ActionCreateDTO;
import com.buukle.agent.insight.module.action.dto.ActionVO;
import com.buukle.agent.insight.module.action.entity.ActionItem;
import com.buukle.agent.insight.module.action.mapper.ActionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Creates and tracks improvement actions. */
@Service
public class ActionService {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_PENDING_REVIEW = "PENDING_REVIEW";
    public static final String STATUS_CLOSED = "CLOSED";
    public static final String STATUS_REOPENED = "REOPENED";
    private static final Set<String> STATUSES = Set.of(STATUS_OPEN, STATUS_IN_PROGRESS,
            STATUS_PENDING_REVIEW, STATUS_CLOSED, STATUS_REOPENED);
    private static final int LIST_LIMIT = 100;

    private final ActionMapper actionMapper;

    public ActionService(ActionMapper actionMapper) {
        this.actionMapper = actionMapper;
    }

    @Transactional
    public ActionVO create(ActionCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.title()) || tenantId == null) {
            throw new IllegalArgumentException("title and tenant are required");
        }
        ActionItem item = new ActionItem();
        item.setTenantId(tenantId);
        item.setFindingId(request.findingId());
        item.setDatasetVersionId(request.datasetVersionId());
        item.setTitle(request.title().trim());
        item.setOwner(request.owner());
        item.setDueDate(request.dueDate());
        item.setMeasure(request.measure());
        item.setStatus(STATUS_OPEN);
        item.setEvidenceNote(request.evidenceNote());
        item.setVerification(request.verification());
        item.setCreatedBy(userId);
        item.setCreatedByName(username);
        item.setCreatedAt(LocalDateTime.now());
        actionMapper.insert(item);
        return toVO(item);
    }

    public List<ActionVO> list(Long tenantId, String status) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return actionMapper.selectList(Wrappers.<ActionItem>lambdaQuery()
                        .eq(ActionItem::getTenantId, tenantId)
                        .eq(ActionItem::getDeleteFlag, false)
                        .eq(StringUtils.hasText(status), ActionItem::getStatus,
                                status == null ? null : status.trim().toUpperCase())
                        .orderByDesc(ActionItem::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(ActionService::toVO)
                .toList();
    }

    public ActionVO updateStatus(Long id, String status, Long tenantId) {
        String normalized = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported action status: " + status);
        }
        ActionItem item = actionMapper.selectOne(Wrappers.<ActionItem>lambdaQuery()
                .eq(ActionItem::getId, id)
                .eq(ActionItem::getTenantId, tenantId)
                .eq(ActionItem::getDeleteFlag, false));
        if (item == null) {
            throw new IllegalArgumentException("action not found");
        }
        item.setStatus(normalized);
        item.setUpdatedAt(LocalDateTime.now());
        actionMapper.updateById(item);
        return toVO(item);
    }

    private static ActionVO toVO(ActionItem item) {
        return new ActionVO(item.getId(), item.getFindingId(), item.getDatasetVersionId(),
                item.getTitle(), item.getOwner(), item.getDueDate(), item.getMeasure(),
                item.getStatus(), item.getEvidenceNote(), item.getVerification(),
                item.getCreatedAt());
    }
}

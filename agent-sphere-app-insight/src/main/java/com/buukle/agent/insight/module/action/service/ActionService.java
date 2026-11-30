package com.buukle.agent.insight.module.action.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.ActionCreateDTO;
import com.buukle.agent.insight.module.action.dto.ActionNotesDTO;
import com.buukle.agent.insight.module.action.dto.ActionLifecycleDTO;
import com.buukle.agent.insight.module.action.dto.ActionVO;
import com.buukle.agent.insight.module.action.entity.ActionItem;
import com.buukle.agent.insight.module.action.entity.Plan;
import com.buukle.agent.insight.module.action.mapper.ActionMapper;
import com.buukle.agent.insight.module.action.mapper.PlanMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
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
    public static final String DECISION_DRAFT = "DRAFT";
    public static final String EXECUTION_NOT_STARTED = "NOT_STARTED";
    public static final String EFFECT_UNVERIFIED = "UNVERIFIED";
    private static final Set<String> DECISIONS = Set.of("DRAFT", "CONFIRMED", "DEFERRED",
            "CANCELLED");
    private static final Set<String> EXECUTIONS = Set.of("NOT_STARTED", "IN_PROGRESS",
            "PENDING_VALIDATION", "CLOSED", "REOPENED");
    private static final Set<String> EFFECTS = Set.of("UNVERIFIED", "VERIFIED", "FAILED",
            "INCONCLUSIVE");
    private static final String SOURCE_MANUAL = "MANUAL";
    private static final Set<String> STATUSES = Set.of(STATUS_OPEN, STATUS_IN_PROGRESS,
            STATUS_PENDING_REVIEW, STATUS_CLOSED, STATUS_REOPENED);
    private static final int LIST_LIMIT = 100;
    private static final int MAX_NOTE_ACTIONS = 20;
    private static final int MAX_NOTE_TITLE = 255;

    private final ActionMapper actionMapper;
    private final PlanMapper planMapper;

    public ActionService(ActionMapper actionMapper, PlanMapper planMapper) {
        this.actionMapper = actionMapper;
        this.planMapper = planMapper;
    }

    @Transactional
    public ActionVO create(ActionCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.title()) || tenantId == null) {
            throw new IllegalArgumentException("title and tenant are required");
        }
        ActionItem item = new ActionItem();
        item.setTenantId(tenantId);
        item.setFindingId(request.findingId());
        item.setPlanId(resolvePlanId(request, tenantId));
        item.setDatasetVersionId(request.datasetVersionId());
        item.setTitle(request.title().trim());
        item.setOwner(request.owner());
        item.setDueDate(request.dueDate());
        item.setMeasure(request.measure());
        item.setStatus(STATUS_OPEN);
        item.setEvidenceNote(request.evidenceNote());
        item.setVerification(request.verification());
        item.setDecisionStatus(DECISION_DRAFT);
        item.setExecutionStatus(EXECUTION_NOT_STARTED);
        item.setEffectStatus(EFFECT_UNVERIFIED);
        item.setSourceType(SOURCE_MANUAL);
        item.setCreatedBy(userId);
        item.setCreatedByName(username);
        item.setCreatedAt(LocalDateTime.now());
        actionMapper.insert(item);
        return toVO(item);
    }

    /** Uses the requested plan, otherwise the latest plan already linked to the finding. */
    private Long resolvePlanId(ActionCreateDTO request, Long tenantId) {
        if (request.planId() != null) {
            return request.planId();
        }
        if (request.findingId() == null) {
            return null;
        }
        Plan plan = planMapper.selectOne(Wrappers.<Plan>lambdaQuery()
                .eq(Plan::getTenantId, tenantId)
                .eq(Plan::getFindingId, request.findingId())
                .eq(Plan::getDeleteFlag, false)
                .orderByDesc(Plan::getId)
                .last("LIMIT 1"));
        return plan == null ? null : plan.getId();
    }

    /** Creates one action draft per non-empty line of meeting notes. */
    @Transactional
    public List<ActionVO> createFromNotes(ActionNotesDTO request, Long tenantId,
                                          Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.notes()) || tenantId == null) {
            throw new IllegalArgumentException("notes and tenant are required");
        }
        List<ActionVO> created = new ArrayList<>();
        for (String line : request.notes().split("\\r?\\n")) {
            String title = line.replaceFirst("^\\s*([-*•]|\\d+[.)])\\s*", "").trim();
            if (title.isEmpty()) {
                continue;
            }
            if (title.length() > MAX_NOTE_TITLE) {
                title = title.substring(0, MAX_NOTE_TITLE);
            }
            ActionCreateDTO item = new ActionCreateDTO(null, request.datasetVersionId(),
                    title, null, null, null, null, null, null);
            created.add(create(item, tenantId, userId, username));
            if (created.size() >= MAX_NOTE_ACTIONS) {
                break;
            }
        }
        return created;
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

    @Transactional
    public ActionVO updateLifecycle(Long id, ActionLifecycleDTO request, Long tenantId) {
        if (request == null) {
            throw new IllegalArgumentException("lifecycle request is required");
        }
        ActionItem item = require(id, tenantId);
        if (StringUtils.hasText(request.decisionStatus())) {
            item.setDecisionStatus(normalize(request.decisionStatus(), DECISIONS,
                    "decision status"));
        }
        if (StringUtils.hasText(request.executionStatus())) {
            item.setExecutionStatus(normalize(request.executionStatus(), EXECUTIONS,
                    "execution status"));
        }
        if (StringUtils.hasText(request.effectStatus())) {
            item.setEffectStatus(normalize(request.effectStatus(), EFFECTS,
                    "effect status"));
        }
        item.setUpdatedAt(LocalDateTime.now());
        if ("CLOSED".equals(item.getExecutionStatus())) {
            item.setClosedAt(LocalDateTime.now());
        }
        actionMapper.updateById(item);
        return toVO(item);
    }

    private static String normalize(String value, Set<String> allowed, String label) {
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new IllegalArgumentException("unsupported " + label + ": " + value);
        }
        return normalized;
    }

    private ActionItem require(Long id, Long tenantId) {
        ActionItem item = actionMapper.selectOne(Wrappers.<ActionItem>lambdaQuery()
                .eq(ActionItem::getId, id)
                .eq(ActionItem::getTenantId, tenantId)
                .eq(ActionItem::getDeleteFlag, false));
        if (item == null) {
            throw new IllegalArgumentException("action not found");
        }
        return item;
    }

    private static ActionVO toVO(ActionItem item) {
        return new ActionVO(item.getId(), item.getFindingId(), item.getPlanId(),
                item.getDatasetVersionId(),
                item.getTitle(), item.getOwner(), item.getDueDate(), item.getMeasure(),
                item.getStatus(), item.getEvidenceNote(), item.getVerification(),
                item.getCreatedAt(), item.getDecisionStatus(), item.getExecutionStatus(),
                item.getEffectStatus(), item.getBaselinePeriod(), item.getBaselineValue(),
                item.getTargetPeriod(), item.getTargetValue(), item.getActualValue(),
                item.getOwnerDepartment(), item.getSourceType());
    }
}

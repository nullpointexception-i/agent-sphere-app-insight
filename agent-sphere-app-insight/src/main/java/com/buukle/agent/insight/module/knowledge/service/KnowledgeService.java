package com.buukle.agent.insight.module.knowledge.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeCreateDTO;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeUsageVO;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeVO;
import com.buukle.agent.insight.module.knowledge.entity.KnowledgeFavorite;
import com.buukle.agent.insight.module.knowledge.entity.KnowledgeItem;
import com.buukle.agent.insight.module.knowledge.entity.KnowledgeUsage;
import com.buukle.agent.insight.module.knowledge.mapper.KnowledgeFavoriteMapper;
import com.buukle.agent.insight.module.knowledge.mapper.KnowledgeMapper;
import com.buukle.agent.insight.module.knowledge.mapper.KnowledgeUsageMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Manages knowledge items and their review status. */
@Service
public class KnowledgeService {

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_PENDING_REVIEW = "PENDING_REVIEW";
    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String STATUS_ARCHIVED = "ARCHIVED";
    private static final Set<String> STATUSES = Set.of(STATUS_DRAFT, STATUS_PENDING_REVIEW,
            STATUS_PUBLISHED, STATUS_ARCHIVED);
    private static final int LIST_LIMIT = 100;
    private static final int USAGE_LIMIT = 20;
    private static final String SCENE_ASK = "ASK";

    private final KnowledgeMapper knowledgeMapper;
    private final KnowledgeFavoriteMapper favoriteMapper;
    private final KnowledgeUsageMapper usageMapper;

    public KnowledgeService(KnowledgeMapper knowledgeMapper,
                            KnowledgeFavoriteMapper favoriteMapper,
                            KnowledgeUsageMapper usageMapper) {
        this.knowledgeMapper = knowledgeMapper;
        this.favoriteMapper = favoriteMapper;
        this.usageMapper = usageMapper;
    }

    public List<KnowledgeVO> list(Long tenantId, String keyword, String category, String status) {
        return knowledgeMapper.selectList(Wrappers.<KnowledgeItem>lambdaQuery()
                        .eq(KnowledgeItem::getTenantId, tenantId)
                        .eq(KnowledgeItem::getDeleteFlag, false)
                        .like(StringUtils.hasText(keyword), KnowledgeItem::getTitle,
                                keyword == null ? null : keyword.trim())
                        .eq(StringUtils.hasText(category), KnowledgeItem::getCategory, category)
                        .eq(StringUtils.hasText(status), KnowledgeItem::getStatus, status)
                        .orderByDesc(KnowledgeItem::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream().map(KnowledgeService::toVO).toList();
    }

    public KnowledgeVO create(KnowledgeCreateDTO request, Long tenantId,
                              Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.title())) {
            throw new IllegalArgumentException("title is required");
        }
        KnowledgeItem item = new KnowledgeItem();
        item.setTenantId(tenantId);
        item.setTitle(request.title().trim());
        item.setCategory(request.category());
        item.setDepartment(request.department());
        item.setSummary(request.summary());
        item.setContent(request.content());
        item.setApplicableConditions(request.applicableConditions());
        item.setStatus(STATUS_DRAFT);
        item.setVersion(1);
        item.setOwnerId(userId);
        item.setOwnerName(username);
        item.setCreatedAt(LocalDateTime.now());
        knowledgeMapper.insert(item);
        return toVO(item);
    }

    public KnowledgeVO publish(Long id, Long tenantId, Long userId) {
        KnowledgeItem item = require(id, tenantId);
        item.setStatus(STATUS_PUBLISHED);
        item.setReviewerId(userId);
        item.setPublishedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        knowledgeMapper.updateById(item);
        return toVO(item);
    }

    /** Moves an item to draft, published, or archived. */
    public KnowledgeVO updateStatus(Long id, String status, Long tenantId, Long userId) {
        String normalized = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported knowledge status: " + status);
        }
        KnowledgeItem item = require(id, tenantId);
        item.setStatus(normalized);
        if (STATUS_PUBLISHED.equals(normalized)) {
            item.setReviewerId(userId);
            item.setPublishedAt(LocalDateTime.now());
        }
        item.setUpdatedAt(LocalDateTime.now());
        knowledgeMapper.updateById(item);
        return toVO(item);
    }

    public Set<Long> favorites(Long tenantId, Long userId) {
        if (tenantId == null || userId == null) {
            return Set.of();
        }
        return favoriteMapper.selectList(Wrappers.<KnowledgeFavorite>lambdaQuery()
                        .eq(KnowledgeFavorite::getTenantId, tenantId)
                        .eq(KnowledgeFavorite::getUserId, userId))
                .stream()
                .map(KnowledgeFavorite::getKnowledgeId)
                .collect(Collectors.toSet());
    }

    public boolean toggleFavorite(Long id, Long tenantId, Long userId) {
        require(id, tenantId);
        if (userId == null) {
            throw new IllegalArgumentException("user is required");
        }
        KnowledgeFavorite existing = favoriteMapper.selectOne(
                Wrappers.<KnowledgeFavorite>lambdaQuery()
                        .eq(KnowledgeFavorite::getTenantId, tenantId)
                        .eq(KnowledgeFavorite::getUserId, userId)
                        .eq(KnowledgeFavorite::getKnowledgeId, id)
                        .last("LIMIT 1"));
        if (existing != null) {
            favoriteMapper.deleteById(existing.getId());
            return false;
        }
        KnowledgeFavorite favorite = new KnowledgeFavorite();
        favorite.setTenantId(tenantId);
        favorite.setKnowledgeId(id);
        favorite.setUserId(userId);
        favorite.setCreatedAt(LocalDateTime.now());
        favoriteMapper.insert(favorite);
        return true;
    }

    public List<KnowledgeVO> byIds(java.util.Collection<Long> ids, Long tenantId) {
        if (ids == null || ids.isEmpty() || tenantId == null) {
            return List.of();
        }
        return knowledgeMapper.selectList(Wrappers.<KnowledgeItem>lambdaQuery()
                        .eq(KnowledgeItem::getTenantId, tenantId)
                        .eq(KnowledgeItem::getDeleteFlag, false)
                        .in(KnowledgeItem::getId, ids))
                .stream()
                .map(KnowledgeService::toVO)
                .toList();
    }

    public List<KnowledgeUsageVO> usage(Long id, Long tenantId) {
        require(id, tenantId);
        return usageMapper.selectList(Wrappers.<KnowledgeUsage>lambdaQuery()
                        .eq(KnowledgeUsage::getTenantId, tenantId)
                        .eq(KnowledgeUsage::getKnowledgeId, id)
                        .orderByDesc(KnowledgeUsage::getId)
                        .last("LIMIT " + USAGE_LIMIT))
                .stream()
                .map(item -> new KnowledgeUsageVO(item.getId(), item.getScene(),
                        item.getUserName(), item.getCreatedAt()))
                .toList();
    }

    public void recordUsage(Long id, Long tenantId, Long userId, String userName, String scene) {
        require(id, tenantId);
        KnowledgeUsage usage = new KnowledgeUsage();
        usage.setTenantId(tenantId);
        usage.setKnowledgeId(id);
        usage.setUserId(userId);
        usage.setUserName(userName);
        usage.setScene(StringUtils.hasText(scene) ? scene.trim().toUpperCase(Locale.ROOT)
                : SCENE_ASK);
        usage.setCreatedAt(LocalDateTime.now());
        usageMapper.insert(usage);
    }

    private KnowledgeItem require(Long id, Long tenantId) {
        KnowledgeItem item = knowledgeMapper.selectOne(Wrappers.<KnowledgeItem>lambdaQuery()
                .eq(KnowledgeItem::getId, id)
                .eq(KnowledgeItem::getTenantId, tenantId)
                .eq(KnowledgeItem::getDeleteFlag, false));
        if (item == null) {
            throw new IllegalArgumentException("knowledge item not found");
        }
        return item;
    }

    private static KnowledgeVO toVO(KnowledgeItem item) {
        return new KnowledgeVO(item.getId(), item.getTitle(), item.getCategory(),
                item.getDepartment(), item.getSummary(), item.getContent(),
                item.getApplicableConditions(), item.getStatus(), item.getVersion(),
                item.getOwnerName(), item.getPublishedAt(), item.getCreatedAt());
    }
}

package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.metric.entity.MetricFavorite;
import com.buukle.agent.insight.module.metric.mapper.MetricFavoriteMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Stores metric favorites per tenant and user. */
@Service
public class MetricFavoriteService {

    private final MetricFavoriteMapper mapper;

    public MetricFavoriteService(MetricFavoriteMapper mapper) {
        this.mapper = mapper;
    }

    public List<String> list(Long tenantId, Long userId) {
        if (tenantId == null || userId == null) {
            throw new IllegalArgumentException("tenant and user are required");
        }
        return mapper.selectList(Wrappers.<MetricFavorite>lambdaQuery()
                        .eq(MetricFavorite::getTenantId, tenantId)
                        .eq(MetricFavorite::getUserId, userId)
                        .orderByAsc(MetricFavorite::getId))
                .stream()
                .map(MetricFavorite::getMetricCode)
                .toList();
    }

    @Transactional
    public List<String> add(Long tenantId, Long userId, String metricCode) {
        if (!StringUtils.hasText(metricCode)) {
            throw new IllegalArgumentException("metric code is required");
        }
        String code = metricCode.trim();
        MetricFavorite existing = mapper.selectOne(Wrappers.<MetricFavorite>lambdaQuery()
                .eq(MetricFavorite::getTenantId, tenantId)
                .eq(MetricFavorite::getUserId, userId)
                .eq(MetricFavorite::getMetricCode, code)
                .last("LIMIT 1"));
        if (existing == null) {
            MetricFavorite favorite = new MetricFavorite();
            favorite.setTenantId(tenantId);
            favorite.setUserId(userId);
            favorite.setMetricCode(code);
            favorite.setCreatedAt(LocalDateTime.now());
            mapper.insert(favorite);
        }
        return list(tenantId, userId);
    }

    @Transactional
    public List<String> remove(Long tenantId, Long userId, String metricCode) {
        mapper.delete(Wrappers.<MetricFavorite>lambdaQuery()
                .eq(MetricFavorite::getTenantId, tenantId)
                .eq(MetricFavorite::getUserId, userId)
                .eq(MetricFavorite::getMetricCode, metricCode));
        return list(tenantId, userId);
    }
}

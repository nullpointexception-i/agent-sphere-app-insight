package com.buukle.agent.insight.module.audit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.audit.dto.AuditLogVO;
import com.buukle.agent.insight.module.audit.entity.AuditLog;
import com.buukle.agent.insight.module.audit.mapper.AuditLogMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Records business actions and lists them for the current tenant. */
@Service
public class AuditService {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogMapper auditLogMapper, ObjectMapper objectMapper) {
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
    }

    public void record(Long tenantId, Long userId, String username, String action,
                       String objectType, String objectId, Map<String, ?> detail) {
        if (tenantId == null || action == null) {
            return;
        }
        AuditLog log = new AuditLog();
        log.setTenantId(tenantId);
        log.setUserId(userId);
        log.setUsername(username);
        log.setAction(action);
        log.setObjectType(objectType);
        log.setObjectId(objectId);
        log.setDetail(writeDetail(detail));
        log.setCreatedAt(LocalDateTime.now());
        auditLogMapper.insert(log);
    }

    public List<AuditLogVO> list(Long tenantId, Integer limit) {
        int effectiveLimit = limit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(MAX_LIMIT, limit));
        return auditLogMapper.selectList(Wrappers.<AuditLog>lambdaQuery()
                        .eq(AuditLog::getTenantId, tenantId)
                        .orderByDesc(AuditLog::getId)
                        .last("LIMIT " + effectiveLimit))
                .stream()
                .map(item -> new AuditLogVO(item.getId(), item.getAction(),
                        item.getObjectType(), item.getObjectId(), item.getDetail(),
                        item.getUsername(), item.getCreatedAt()))
                .toList();
    }

    private String writeDetail(Map<String, ?> detail) {
        if (detail == null || detail.isEmpty()) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(detail);
        } catch (Exception e) {
            return "{}";
        }
    }
}

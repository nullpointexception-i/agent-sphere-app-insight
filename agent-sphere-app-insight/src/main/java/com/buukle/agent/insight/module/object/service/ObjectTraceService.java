package com.buukle.agent.insight.module.object.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.object.entity.InsightObjectLink;
import com.buukle.agent.insight.module.object.entity.InsightObjectRef;
import com.buukle.agent.insight.module.object.entity.InsightObjectType;
import com.buukle.agent.insight.module.object.dto.ObjectTraceVO;
import com.buukle.agent.insight.module.object.mapper.InsightObjectLinkMapper;
import com.buukle.agent.insight.module.object.mapper.InsightObjectRefMapper;
import com.buukle.agent.insight.module.object.mapper.InsightObjectTypeMapper;
import com.buukle.agent.insight.pack.PackManifest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Registers pack object metadata and resolves object relations for tracing. */
@Service
public class ObjectTraceService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final int LINK_LIMIT = 200;

    private final InsightObjectTypeMapper typeMapper;
    private final InsightObjectRefMapper refMapper;
    private final InsightObjectLinkMapper linkMapper;
    private final ObjectMapper objectMapper;

    public ObjectTraceService(InsightObjectTypeMapper typeMapper,
                              InsightObjectRefMapper refMapper,
                              InsightObjectLinkMapper linkMapper,
                              ObjectMapper objectMapper) {
        this.typeMapper = typeMapper;
        this.refMapper = refMapper;
        this.linkMapper = linkMapper;
        this.objectMapper = objectMapper;
    }

    /** Idempotently registers every object type declared by a pack. */
    @Transactional
    public void syncTypes(Long tenantId, String packCode, PackManifest manifest) {
        if (tenantId == null || !StringUtils.hasText(packCode) || manifest == null) {
            throw new IllegalArgumentException("tenant, packCode and manifest are required");
        }
        LocalDateTime now = LocalDateTime.now();
        for (PackManifest.ObjectType declared : manifest.objectTypes()) {
            InsightObjectType type = typeMapper.selectOne(Wrappers.<InsightObjectType>lambdaQuery()
                    .eq(InsightObjectType::getTenantId, tenantId)
                    .eq(InsightObjectType::getPackCode, packCode)
                    .eq(InsightObjectType::getTypeCode, declared.code())
                    .eq(InsightObjectType::getDeleteFlag, false)
                    .last("LIMIT 1"));
            if (type == null) {
                type = new InsightObjectType();
                type.setTenantId(tenantId);
                type.setPackCode(packCode);
                type.setTypeCode(declared.code());
                type.setCreatedAt(now);
            }
            type.setName(declared.name());
            type.setGrain(declared.grain());
            type.setKeyFields(write(declared.keyFields()));
            type.setTemporalRule(declared.temporalRule());
            type.setStatus(STATUS_ACTIVE);
            type.setDeleteFlag(false);
            type.setUpdatedAt(now);
            if (type.getId() == null) {
                typeMapper.insert(type);
            } else {
                typeMapper.updateById(type);
            }
        }
    }

    public List<InsightObjectType> types(Long tenantId, String packCode) {
        if (tenantId == null || !StringUtils.hasText(packCode)) {
            throw new IllegalArgumentException("tenant and packCode are required");
        }
        return typeMapper.selectList(Wrappers.<InsightObjectType>lambdaQuery()
                .eq(InsightObjectType::getTenantId, tenantId)
                .eq(InsightObjectType::getPackCode, packCode)
                .eq(InsightObjectType::getDeleteFlag, false)
                .orderByAsc(InsightObjectType::getTypeCode));
    }

    @Transactional
    public InsightObjectRef upsertRef(Long tenantId, String packCode, String typeCode,
                                      String objectKey, String displayName, String sourceTable,
                                      String sourceKeyJson, LocalDate asOf) {
        if (tenantId == null || !StringUtils.hasText(packCode)
                || !StringUtils.hasText(typeCode) || !StringUtils.hasText(objectKey)) {
            throw new IllegalArgumentException("tenant, packCode, typeCode and objectKey are required");
        }
        InsightObjectRef ref = refMapper.selectOne(Wrappers.<InsightObjectRef>lambdaQuery()
                .eq(InsightObjectRef::getTenantId, tenantId)
                .eq(InsightObjectRef::getPackCode, packCode)
                .eq(InsightObjectRef::getTypeCode, typeCode)
                .eq(InsightObjectRef::getObjectKey, objectKey)
                .eq(InsightObjectRef::getDeleteFlag, false)
                .last("LIMIT 1"));
        LocalDateTime now = LocalDateTime.now();
        if (ref == null) {
            ref = new InsightObjectRef();
            ref.setTenantId(tenantId);
            ref.setPackCode(packCode);
            ref.setTypeCode(typeCode);
            ref.setObjectKey(objectKey);
            ref.setCreatedAt(now);
        }
        ref.setDisplayName(displayName);
        ref.setSourceTable(sourceTable);
        ref.setSourceKey(sourceKeyJson);
        ref.setAsOf(asOf);
        ref.setStatus(STATUS_ACTIVE);
        ref.setDeleteFlag(false);
        ref.setUpdatedAt(now);
        if (ref.getId() == null) {
            refMapper.insert(ref);
        } else {
            refMapper.updateById(ref);
        }
        return ref;
    }

    @Transactional
    public InsightObjectLink link(Long tenantId, String packCode, String relationCode,
                                  String fromType, String fromKey, String toType, String toKey,
                                  String sourceTable, LocalDate validFrom, LocalDate validTo) {
        InsightObjectLink link = new InsightObjectLink();
        link.setTenantId(tenantId);
        link.setPackCode(packCode);
        link.setRelationCode(relationCode);
        link.setFromType(fromType);
        link.setFromKey(fromKey);
        link.setToType(toType);
        link.setToKey(toKey);
        link.setSourceTable(sourceTable);
        link.setValidFrom(validFrom);
        link.setValidTo(validTo);
        link.setDeleteFlag(false);
        link.setCreatedAt(LocalDateTime.now());
        linkMapper.insert(link);
        return link;
    }

    public List<InsightObjectLink> outgoing(Long tenantId, String packCode, String typeCode,
                                            String objectKey) {
        return linkMapper.selectList(Wrappers.<InsightObjectLink>lambdaQuery()
                .eq(InsightObjectLink::getTenantId, tenantId)
                .eq(InsightObjectLink::getPackCode, packCode)
                .eq(InsightObjectLink::getFromType, typeCode)
                .eq(InsightObjectLink::getFromKey, objectKey)
                .eq(InsightObjectLink::getDeleteFlag, false)
                .last("LIMIT " + LINK_LIMIT));
    }

    public List<InsightObjectLink> incoming(Long tenantId, String packCode, String typeCode,
                                            String objectKey) {
        return linkMapper.selectList(Wrappers.<InsightObjectLink>lambdaQuery()
                .eq(InsightObjectLink::getTenantId, tenantId)
                .eq(InsightObjectLink::getPackCode, packCode)
                .eq(InsightObjectLink::getToType, typeCode)
                .eq(InsightObjectLink::getToKey, objectKey)
                .eq(InsightObjectLink::getDeleteFlag, false)
                .last("LIMIT " + LINK_LIMIT));
    }

    public InsightObjectRef findRef(Long tenantId, String packCode, String typeCode,
                                    String objectKey) {
        if (tenantId == null || !StringUtils.hasText(packCode)
                || !StringUtils.hasText(typeCode) || !StringUtils.hasText(objectKey)) {
            throw new IllegalArgumentException(
                    "tenant, packCode, typeCode and objectKey are required");
        }
        return refMapper.selectOne(Wrappers.<InsightObjectRef>lambdaQuery()
                .eq(InsightObjectRef::getTenantId, tenantId)
                .eq(InsightObjectRef::getPackCode, packCode)
                .eq(InsightObjectRef::getTypeCode, typeCode)
                .eq(InsightObjectRef::getObjectKey, objectKey)
                .eq(InsightObjectRef::getDeleteFlag, false)
                .last("LIMIT 1"));
    }

    public ObjectTraceVO trace(Long tenantId, String packCode, String typeCode,
                               String objectKey) {
        return new ObjectTraceVO(findRef(tenantId, packCode, typeCode, objectKey),
                outgoing(tenantId, packCode, typeCode, objectKey),
                incoming(tenantId, packCode, typeCode, objectKey));
    }

    private String write(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values == null ? List.of() : values);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize object key fields");
        }
    }
}

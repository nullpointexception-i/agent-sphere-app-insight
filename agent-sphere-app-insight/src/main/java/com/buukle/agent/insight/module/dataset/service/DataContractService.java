package com.buukle.agent.insight.module.dataset.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.DataContractDTO;
import com.buukle.agent.insight.module.dataset.dto.DataContractVO;
import com.buukle.agent.insight.module.dataset.entity.DataContract;
import com.buukle.agent.insight.module.dataset.mapper.DataContractMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Stores reviewed pack data contracts. */
@Service
public class DataContractService {

    private static final String STATUS_DRAFT = "DRAFT";

    private final DataContractMapper mapper;
    private final ObjectMapper objectMapper;

    public DataContractService(DataContractMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    public List<DataContractVO> list(Long tenantId, String packCode) {
        if (tenantId == null || !StringUtils.hasText(packCode)) {
            throw new IllegalArgumentException("tenant and packCode are required");
        }
        return mapper.selectList(Wrappers.<DataContract>lambdaQuery()
                        .eq(DataContract::getTenantId, tenantId)
                        .eq(DataContract::getPackCode, packCode)
                        .eq(DataContract::getDeleteFlag, false)
                        .orderByAsc(DataContract::getContractCode))
                .stream()
                .map(this::toVO)
                .toList();
    }

    @Transactional
    public DataContractVO save(Long tenantId, String packCode, DataContractDTO request,
                               Long userId, String username) {
        if (tenantId == null || !StringUtils.hasText(packCode) || request == null) {
            throw new IllegalArgumentException("tenant, packCode and request are required");
        }
        DataContract contract = mapper.selectOne(Wrappers.<DataContract>lambdaQuery()
                .eq(DataContract::getTenantId, tenantId)
                .eq(DataContract::getPackCode, packCode)
                .eq(DataContract::getContractCode, request.code())
                .eq(DataContract::getVersion, request.version())
                .eq(DataContract::getDeleteFlag, false)
                .last("LIMIT 1"));
        LocalDateTime now = LocalDateTime.now();
        if (contract == null) {
            contract = new DataContract();
            contract.setTenantId(tenantId);
            contract.setPackCode(packCode);
            contract.setContractCode(request.code());
            contract.setVersion(request.version());
            contract.setCreatedBy(userId);
            contract.setCreatedByName(username);
            contract.setCreatedAt(now);
        }
        contract.setName(request.name());
        contract.setScope(request.scope());
        contract.setFields(write(request.fields()));
        contract.setStatus(StringUtils.hasText(request.status())
                ? request.status().trim().toUpperCase() : STATUS_DRAFT);
        contract.setDeleteFlag(false);
        contract.setUpdatedBy(userId);
        contract.setUpdatedAt(now);
        if (contract.getId() == null) {
            mapper.insert(contract);
        } else {
            mapper.updateById(contract);
        }
        return toVO(contract);
    }

    private String write(Map<String, Object> fields) {
        if (fields == null || fields.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(fields);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize contract fields");
        }
    }

    private Map<String, Object> read(String fields) {
        if (!StringUtils.hasText(fields)) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(fields, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read contract fields");
        }
    }

    private DataContractVO toVO(DataContract contract) {
        return new DataContractVO(contract.getId(), contract.getContractCode(),
                contract.getName(), contract.getScope(), contract.getVersion(),
                read(contract.getFields()), contract.getStatus(), contract.getUpdatedAt());
    }
}

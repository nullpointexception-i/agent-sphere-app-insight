package com.buukle.agent.insight.module.finding.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.finding.entity.RuleDefinition;
import com.buukle.agent.insight.module.finding.mapper.RuleDefinitionMapper;
import com.buukle.agent.insight.pack.PackManifest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Persists versioned rule definitions declared by an industry pack. */
@Service
public class RuleDefinitionService {

    private static final String STATUS_ACTIVE = "ACTIVE";

    private final RuleDefinitionMapper mapper;

    public RuleDefinitionService(RuleDefinitionMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public void sync(Long tenantId, String packCode, PackManifest manifest) {
        if (tenantId == null || !StringUtils.hasText(packCode) || manifest == null) {
            throw new IllegalArgumentException("tenant, packCode and manifest are required");
        }
        LocalDateTime now = LocalDateTime.now();
        for (PackManifest.Rule declared : manifest.rules()) {
            RuleDefinition definition = mapper.selectOne(Wrappers.<RuleDefinition>lambdaQuery()
                    .eq(RuleDefinition::getTenantId, tenantId)
                    .eq(RuleDefinition::getPackCode, packCode)
                    .eq(RuleDefinition::getRuleCode, declared.code())
                    .eq(RuleDefinition::getVersion, manifest.version())
                    .eq(RuleDefinition::getDeleteFlag, false)
                    .last("LIMIT 1"));
            if (definition == null) {
                definition = new RuleDefinition();
                definition.setTenantId(tenantId);
                definition.setPackCode(packCode);
                definition.setRuleCode(declared.code());
                definition.setVersion(manifest.version());
                definition.setCreatedAt(now);
            }
            definition.setName(declared.name());
            definition.setGrain(declared.grain());
            definition.setFormula(declared.formula());
            definition.setOwnerDepartment(declared.ownerDepartment());
            definition.setOverlapGroup(declared.overlapGroup());
            definition.setStatus(STATUS_ACTIVE);
            definition.setDeleteFlag(false);
            definition.setUpdatedAt(now);
            if (definition.getId() == null) {
                mapper.insert(definition);
            } else {
                mapper.updateById(definition);
            }
        }
    }

    public List<RuleDefinition> definitions(Long tenantId, String packCode) {
        if (tenantId == null || !StringUtils.hasText(packCode)) {
            throw new IllegalArgumentException("tenant and packCode are required");
        }
        return mapper.selectList(Wrappers.<RuleDefinition>lambdaQuery()
                .eq(RuleDefinition::getTenantId, tenantId)
                .eq(RuleDefinition::getPackCode, packCode)
                .eq(RuleDefinition::getDeleteFlag, false)
                .orderByAsc(RuleDefinition::getRuleCode));
    }
}

package com.buukle.agent.insight.pack;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.pack.entity.PackDatasetBinding;
import com.buukle.agent.insight.pack.mapper.PackDatasetBindingMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Persists which imported dataset version supplies one pack object type. */
@Service
public class PackDatasetBindingService {

    private static final String STATUS_ACTIVE = "ACTIVE";

    private final PackDatasetBindingMapper bindingMapper;

    public PackDatasetBindingService(PackDatasetBindingMapper bindingMapper) {
        this.bindingMapper = bindingMapper;
    }

    @Transactional
    public PackDatasetBinding bind(Long tenantId, String packCode, String objectType,
                                   Long datasetId, Long datasetVersionId, String sheetName,
                                   String grain, String periodField) {
        if (tenantId == null || !StringUtils.hasText(packCode)
                || !StringUtils.hasText(objectType) || !StringUtils.hasText(sheetName)) {
            throw new IllegalArgumentException(
                    "tenant, packCode, objectType and sheetName are required");
        }
        PackDatasetBinding binding = bindingMapper.selectOne(
                Wrappers.<PackDatasetBinding>lambdaQuery()
                        .eq(PackDatasetBinding::getTenantId, tenantId)
                        .eq(PackDatasetBinding::getPackCode, packCode)
                        .eq(PackDatasetBinding::getObjectType, objectType)
                        .eq(PackDatasetBinding::getSheetName, sheetName)
                        .eq(PackDatasetBinding::getDeleteFlag, false)
                        .last("LIMIT 1"));
        LocalDateTime now = LocalDateTime.now();
        if (binding == null) {
            binding = new PackDatasetBinding();
            binding.setTenantId(tenantId);
            binding.setPackCode(packCode);
            binding.setObjectType(objectType);
            binding.setSheetName(sheetName);
            binding.setCreatedAt(now);
        }
        binding.setDatasetId(datasetId);
        binding.setDatasetVersionId(datasetVersionId);
        binding.setGrain(grain);
        binding.setPeriodField(periodField);
        binding.setStatus(STATUS_ACTIVE);
        binding.setDeleteFlag(false);
        binding.setUpdatedAt(now);
        if (binding.getId() == null) {
            bindingMapper.insert(binding);
        } else {
            bindingMapper.updateById(binding);
        }
        return binding;
    }

    public List<PackDatasetBinding> byObjectType(Long tenantId, String packCode,
                                                 String objectType) {
        return bindingMapper.selectList(Wrappers.<PackDatasetBinding>lambdaQuery()
                .eq(PackDatasetBinding::getTenantId, tenantId)
                .eq(PackDatasetBinding::getPackCode, packCode)
                .eq(PackDatasetBinding::getObjectType, objectType)
                .eq(PackDatasetBinding::getDeleteFlag, false)
                .orderByDesc(PackDatasetBinding::getId));
    }

    public List<PackDatasetBinding> all(Long tenantId, String packCode) {
        return bindingMapper.selectList(Wrappers.<PackDatasetBinding>lambdaQuery()
                .eq(PackDatasetBinding::getTenantId, tenantId)
                .eq(PackDatasetBinding::getPackCode, packCode)
                .eq(PackDatasetBinding::getDeleteFlag, false)
                .orderByAsc(PackDatasetBinding::getObjectType)
                .orderByDesc(PackDatasetBinding::getId));
    }
}

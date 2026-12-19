package com.buukle.agent.insight.pack;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.pack.dto.PackBindDTO;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import com.buukle.agent.insight.pack.dto.PackSummaryVO;
import com.buukle.agent.insight.pack.entity.PackBinding;
import com.buukle.agent.insight.pack.mapper.PackBindingMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Resolves manifests and persists tenant pack bindings. */
@Service
public class PackBindingService {

    private final PackRegistry packRegistry;
    private final PackBindingMapper bindingMapper;
    private final ObjectMapper objectMapper;

    public PackBindingService(PackRegistry packRegistry, PackBindingMapper bindingMapper,
                              ObjectMapper objectMapper) {
        this.packRegistry = packRegistry;
        this.bindingMapper = bindingMapper;
        this.objectMapper = objectMapper;
    }

    public List<PackSummaryVO> summaries() {
        return packRegistry.all().stream()
                .map(manifest -> new PackSummaryVO(
                        manifest.code(), manifest.name(), manifest.version(),
                        manifest.compatibleCore(), manifest.status(),
                        manifest.objectTypes().size(), manifest.metrics().size(),
                        manifest.rules().size(), manifest.pages().size()))
                .toList();
    }

    public List<PackBindingVO> list(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return bindingMapper.selectList(Wrappers.<PackBinding>lambdaQuery()
                        .eq(PackBinding::getTenantId, tenantId)
                        .eq(PackBinding::getDeleteFlag, false)
                        .orderByAsc(PackBinding::getPackCode))
                .stream()
                .map(this::toVO)
                .toList();
    }

    public PackBindingVO active(Long tenantId, String packCode) {
        if (tenantId == null || !StringUtils.hasText(packCode)) {
            throw new IllegalArgumentException("tenant and packCode are required");
        }
        PackBinding binding = activeBinding(tenantId, packCode);
        return binding == null ? null : toVO(binding);
    }

    @Transactional
    public PackBindingVO bind(Long tenantId, String packCode, PackBindDTO request,
                              Long userId, String username) {
        if (tenantId == null || !StringUtils.hasText(packCode)) {
            throw new IllegalArgumentException("tenant and packCode are required");
        }
        PackManifest manifest = packRegistry.require(packCode);
        String version = request == null || !StringUtils.hasText(request.version())
                ? manifest.version() : request.version().trim();
        if (!version.equals(manifest.version())) {
            throw new IllegalArgumentException("unsupported pack version: " + version
                    + "; available version is " + manifest.version());
        }

        PackBinding binding = activeBinding(tenantId, packCode);
        LocalDateTime now = LocalDateTime.now();
        if (binding == null) {
            binding = new PackBinding();
            binding.setTenantId(tenantId);
            binding.setPackCode(packCode);
            binding.setCreatedBy(userId);
            binding.setCreatedByName(username);
            binding.setCreatedAt(now);
        }
        binding.setPackVersion(version);
        binding.setStatus(PackBindingStatus.ACTIVE.name());
        String config = request == null || request.config() == null
                ? binding.getConfig() : writeConfig(request.config());
        binding.setConfig(config);
        binding.setDeleteFlag(false);
        binding.setUpdatedBy(userId);
        binding.setUpdatedAt(now);
        if (binding.getId() == null) {
            bindingMapper.insert(binding);
        } else {
            bindingMapper.updateById(binding);
        }
        return toVO(binding);
    }

    private PackBinding activeBinding(Long tenantId, String packCode) {
        return bindingMapper.selectOne(Wrappers.<PackBinding>lambdaQuery()
                .eq(PackBinding::getTenantId, tenantId)
                .eq(PackBinding::getPackCode, packCode)
                .eq(PackBinding::getDeleteFlag, false)
                .last("LIMIT 1"));
    }

    private String writeConfig(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(config);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize pack config");
        }
    }

    private Map<String, Object> readConfig(String config) {
        if (!StringUtils.hasText(config)) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(config, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read pack config");
        }
    }

    private PackBindingVO toVO(PackBinding binding) {
        return new PackBindingVO(binding.getId(), binding.getTenantId(), binding.getPackCode(),
                binding.getPackVersion(), binding.getStatus(), readConfig(binding.getConfig()),
                binding.getCreatedAt(), binding.getUpdatedAt());
    }
}

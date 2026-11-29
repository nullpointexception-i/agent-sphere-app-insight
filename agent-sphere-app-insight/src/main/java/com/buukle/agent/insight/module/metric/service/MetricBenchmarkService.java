package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.metric.dto.MetricBenchmarkCreateDTO;
import com.buukle.agent.insight.module.metric.dto.MetricBenchmarkVO;
import com.buukle.agent.insight.module.metric.entity.MetricBenchmark;
import com.buukle.agent.insight.module.metric.mapper.MetricBenchmarkMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Stores metric benchmarks for period comparisons. */
@Service
public class MetricBenchmarkService {

    private static final String STATUS_ACTIVE = "ACTIVE";

    private final MetricBenchmarkMapper mapper;

    public MetricBenchmarkService(MetricBenchmarkMapper mapper) {
        this.mapper = mapper;
    }

    public List<MetricBenchmarkVO> list(Long tenantId, String metricCode) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return mapper.selectList(Wrappers.<MetricBenchmark>lambdaQuery()
                        .eq(MetricBenchmark::getTenantId, tenantId)
                        .eq(MetricBenchmark::getDeleteFlag, false)
                        .eq(StringUtils.hasText(metricCode), MetricBenchmark::getMetricCode, metricCode)
                        .orderByDesc(MetricBenchmark::getStartPeriod)
                        .orderByDesc(MetricBenchmark::getId))
                .stream()
                .map(MetricBenchmarkService::toVO)
                .toList();
    }

    @Transactional
    public MetricBenchmarkVO create(MetricBenchmarkCreateDTO request, Long tenantId,
                                    Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.metricCode())
                || !StringUtils.hasText(request.benchmarkType())
                || !StringUtils.hasText(request.name())
                || !StringUtils.hasText(request.startPeriod())) {
            throw new IllegalArgumentException(
                    "metricCode, benchmarkType, name and startPeriod are required");
        }
        MetricBenchmark benchmark = new MetricBenchmark();
        benchmark.setTenantId(tenantId);
        benchmark.setMetricCode(request.metricCode().trim());
        benchmark.setScopeType(StringUtils.hasText(request.scopeType())
                ? request.scopeType().trim() : "ALL");
        benchmark.setScopeKey(request.scopeKey());
        benchmark.setBenchmarkType(request.benchmarkType().trim());
        benchmark.setName(request.name().trim());
        benchmark.setValue(request.value());
        benchmark.setSource(request.source());
        benchmark.setStartPeriod(request.startPeriod().trim());
        benchmark.setEndPeriod(request.endPeriod());
        benchmark.setStatus(STATUS_ACTIVE);
        benchmark.setDeleteFlag(false);
        benchmark.setCreatedBy(userId);
        benchmark.setCreatedByName(username);
        benchmark.setCreatedAt(LocalDateTime.now());
        mapper.insert(benchmark);
        return toVO(benchmark);
    }

    private static MetricBenchmarkVO toVO(MetricBenchmark benchmark) {
        return new MetricBenchmarkVO(benchmark.getId(), benchmark.getMetricCode(),
                benchmark.getScopeType(), benchmark.getScopeKey(), benchmark.getBenchmarkType(),
                benchmark.getName(), benchmark.getValue(), benchmark.getSource(),
                benchmark.getStartPeriod(), benchmark.getEndPeriod(), benchmark.getStatus());
    }
}

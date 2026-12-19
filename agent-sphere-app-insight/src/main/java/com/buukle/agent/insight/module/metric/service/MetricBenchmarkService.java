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

    /** Resolve only active, tenant-owned benchmarks that cover the report period and scope. */
    public List<MetricBenchmarkVO> applicable(Long tenantId, String packCode, String metricCode,
                                              String scopeType, String scopeKey, String period) {
        if (tenantId == null || !StringUtils.hasText(metricCode) || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant, metricCode and period are required");
        }
        return mapper.selectList(Wrappers.<MetricBenchmark>lambdaQuery()
                        .eq(MetricBenchmark::getTenantId, tenantId)
                        .eq(MetricBenchmark::getMetricCode, metricCode)
                        .eq(MetricBenchmark::getScopeType, StringUtils.hasText(scopeType) ? scopeType : "ALL")
                        .eq(scopeKey != null, MetricBenchmark::getScopeKey, scopeKey)
                        .isNull(scopeKey == null, MetricBenchmark::getScopeKey)
                        .eq(MetricBenchmark::getStatus, STATUS_ACTIVE)
                        .eq(MetricBenchmark::getDeleteFlag, false)
                        .orderByDesc(MetricBenchmark::getId))
                .stream()
                .filter(item -> covers(item, period))
                .map(MetricBenchmarkService::toVO)
                .toList();
    }

    private static boolean covers(MetricBenchmark benchmark, String period) {
        return benchmark.getStartPeriod() != null && benchmark.getStartPeriod().compareTo(period) <= 0
                && (benchmark.getEndPeriod() == null || benchmark.getEndPeriod().compareTo(period) >= 0);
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

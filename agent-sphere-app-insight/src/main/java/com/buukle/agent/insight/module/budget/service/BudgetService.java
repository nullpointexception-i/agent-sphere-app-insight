package com.buukle.agent.insight.module.budget.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.budget.dto.BudgetCreateDTO;
import com.buukle.agent.insight.module.budget.dto.BudgetVO;
import com.buukle.agent.insight.module.budget.entity.Budget;
import com.buukle.agent.insight.module.budget.mapper.BudgetMapper;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.PackBindingStatus;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Manages budget targets and compares them with the current actuals. */
@Service
public class BudgetService {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_SUBMITTED = "SUBMITTED";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_CLOSED = "CLOSED";
    private static final Set<String> STATUSES =
            Set.of(STATUS_DRAFT, STATUS_SUBMITTED, STATUS_APPROVED, STATUS_CLOSED);
    private static final String DEFAULT_DEPARTMENT = "ALL";
    private static final int LIST_LIMIT = 200;

    private final BudgetMapper budgetMapper;
    private final DatasetService datasetService;
    private final MetricResultService metricResults;
    private final PackBindingService packBindings;

    public BudgetService(BudgetMapper budgetMapper, DatasetService datasetService,
                         MetricResultService metricResults, PackBindingService packBindings) {
        this.budgetMapper = budgetMapper;
        this.datasetService = datasetService;
        this.metricResults = metricResults;
        this.packBindings = packBindings;
    }

    public List<BudgetVO> list(Integer year, Long datasetVersionId, Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        Long versionId = datasetVersionId;
        if (versionId == null) {
            DatasetVersion latest = datasetService.latest(tenantId);
            versionId = latest == null ? null : latest.getId();
        }
        Long effectiveVersionId = versionId;
        return budgetMapper.selectList(Wrappers.<Budget>lambdaQuery()
                        .eq(Budget::getTenantId, tenantId)
                        .eq(Budget::getDeleteFlag, false)
                        .eq(year != null, Budget::getBudgetYear, year)
                        .orderByDesc(Budget::getBudgetYear)
                        .orderByAsc(Budget::getMetricCode)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(budget -> toVO(budget, effectiveVersionId, tenantId))
                .toList();
    }

    @Transactional
    public BudgetVO create(BudgetCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || request.budgetYear() == null
                || !StringUtils.hasText(request.metricCode()) || tenantId == null) {
            throw new IllegalArgumentException("year, metricCode and tenant are required");
        }
        Budget budget = new Budget();
        budget.setTenantId(tenantId);
        budget.setBudgetYear(request.budgetYear());
        budget.setDepartment(StringUtils.hasText(request.department())
                ? request.department().trim() : DEFAULT_DEPARTMENT);
        budget.setMetricCode(request.metricCode().trim().toUpperCase(Locale.ROOT));
        budget.setTargetValue(request.targetValue());
        budget.setVersion(1);
        budget.setStatus(STATUS_DRAFT);
        budget.setRemark(request.remark());
        budget.setCreatedBy(userId);
        budget.setCreatedByName(username);
        budget.setCreatedAt(LocalDateTime.now());
        budgetMapper.insert(budget);
        return toVO(budget, null, tenantId);
    }

    @Transactional
    public BudgetVO updateStatus(Long id, String status, Long tenantId) {
        String normalized = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported budget status: " + status);
        }
        Budget budget = budgetMapper.selectOne(Wrappers.<Budget>lambdaQuery()
                .eq(Budget::getId, id)
                .eq(Budget::getTenantId, tenantId)
                .eq(Budget::getDeleteFlag, false));
        if (budget == null) {
            throw new IllegalArgumentException("budget not found");
        }
        budget.setStatus(normalized);
        budget.setUpdatedAt(LocalDateTime.now());
        budgetMapper.updateById(budget);
        return toVO(budget, null, tenantId);
    }

    private BudgetVO toVO(Budget budget, Long datasetVersionId, Long tenantId) {
        BigDecimal actual = currentActual(budget.getMetricCode(), datasetVersionId, tenantId);
        BigDecimal variance = actual == null || budget.getTargetValue() == null ? null
                : actual.subtract(budget.getTargetValue());
        return new BudgetVO(budget.getId(), budget.getBudgetYear(), budget.getDepartment(),
                budget.getMetricCode(), budget.getTargetValue(), actual, variance,
                budget.getVersion(), budget.getStatus(), budget.getRemark(),
                budget.getCreatedAt());
    }

    private BigDecimal currentActual(String metricCode, Long datasetVersionId, Long tenantId) {
        if (datasetVersionId == null) {
            return null;
        }
        DatasetVersionVO version;
        try {
            version = datasetService.version(datasetVersionId, tenantId);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        List<PackBindingVO> active = packBindings.list(tenantId).stream()
                .filter(binding -> PackBindingStatus.ACTIVE.name().equals(binding.status()))
                .toList();
        if (active.size() != 1) {
            return null;
        }
        return metricResults.list(tenantId, active.getFirst().packCode(), metricCode,
                        datasetVersionId, version.businessMonth()).stream()
                .map(MetricResult::getValue)
                .findFirst()
                .orElse(null);
    }
}

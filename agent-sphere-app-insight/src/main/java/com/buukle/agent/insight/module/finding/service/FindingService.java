package com.buukle.agent.insight.module.finding.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.FindingCandidate;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.finding.dto.EvidenceVO;
import com.buukle.agent.insight.module.finding.dto.FindingAssignmentDTO;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.entity.Evidence;
import com.buukle.agent.insight.module.finding.entity.Finding;
import com.buukle.agent.insight.module.finding.mapper.EvidenceMapper;
import com.buukle.agent.insight.module.finding.mapper.FindingMapper;
import com.buukle.agent.insight.module.metric.dto.MetricBreakdownVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Computes and persists findings from imported dataset rows. */
@Service
public class FindingService {

    private static final String RULE_D01 = "D01";
    private static final String RULE_D02 = "D02";
    private static final String RULE_D03 = "D03";
    private static final String RULE_D04 = "D04";
    private static final String RULE_D05 = "D05";
    private static final String RULE_D06 = "D06";
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_ACKNOWLEDGED = "ACKNOWLEDGED";
    private static final String STATUS_RESOLVED = "RESOLVED";
    private static final Set<String> ALLOWED_STATUSES =
            Set.of(STATUS_PENDING, STATUS_ACKNOWLEDGED, STATUS_RESOLVED);
    private static final String CAUSE_UNCONFIRMED = "UNCONFIRMED";
    private static final String FIELD_CONTRIBUTION = "contribution";
    private static final String FIELD_GROSS_PROFIT = "gross_profit";
    private static final String FIELD_RECEIVABLE = "receivable_amount";
    private static final String FIELD_OVERDUE_DAYS = "overdue_days";
    private static final String FIELD_ORDER_LINE = "order_line";
    private static final String FIELD_FIRST_PASS_QTY = "first_pass_qty";
    private static final String FIELD_INSPECTED_QTY = "inspected_qty";
    private static final String FIELD_MATERIAL_COST = "material_cost";
    private static final String FIELD_STANDARD_MATERIAL_COST = "standard_material_cost";
    private static final String FIELD_REMAINING_QTY = "remaining_qty";
    private static final String FIELD_DEMAND_STATUS = "demand_status";
    private static final String FIELD_PRODUCTION_BATCH = "production_batch";
    private static final String OBSOLETE_DEMAND_PATTERN = "%旧BOM失效%";
    private static final BigDecimal FPY_THRESHOLD = new BigDecimal("0.95");
    private static final BigDecimal MATERIAL_DELTA_THRESHOLD = new BigDecimal("0.05");
    private static final String SOURCE_TABLE = "insight_dataset_row";
    private static final String PERIOD_UNKNOWN = "unknown";
    private static final int MAX_FINDINGS = 100;

    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final DatasetRowMapper datasetRowMapper;
    private final FindingMapper findingMapper;
    private final EvidenceMapper evidenceMapper;

    public FindingService(DatasetVersionMapper datasetVersionMapper,
                          FieldMappingMapper fieldMappingMapper,
                          DatasetRowMapper datasetRowMapper,
                          FindingMapper findingMapper,
                          EvidenceMapper evidenceMapper) {
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.datasetRowMapper = datasetRowMapper;
        this.findingMapper = findingMapper;
        this.evidenceMapper = evidenceMapper;
    }

    public List<FindingVO> findings(Long datasetVersionId, Long tenantId) {
        return findings(datasetVersionId, tenantId, null, null);
    }

    public List<FindingVO> findings(Long datasetVersionId, Long tenantId,
                                    String ruleId, String status) {
        requireVersion(datasetVersionId, tenantId);
        List<Finding> persisted = findingMapper.selectList(Wrappers.<Finding>lambdaQuery()
                .eq(Finding::getDatasetVersionId, datasetVersionId)
                .eq(Finding::getTenantId, tenantId)
                .eq(Finding::getDeleteFlag, false)
                .eq(StringUtils.hasText(ruleId), Finding::getRuleId, ruleId)
                .eq(StringUtils.hasText(status), Finding::getStatus, status)
                .orderByAsc(Finding::getId));
        if (!persisted.isEmpty()) {
            return persisted.stream().map(FindingService::toVO).toList();
        }
        return compute(datasetVersionId).stream()
                .filter(item -> !StringUtils.hasText(ruleId) || ruleId.equals(item.getRuleId()))
                .filter(item -> !StringUtils.hasText(status) || STATUS_PENDING.equals(status))
                .map(item -> new FindingVO(null, item.getRuleId(), item.getObjectKey(),
                        item.getAmount().abs(), STATUS_PENDING, null, null, null, null))
                .toList();
    }

    @Transactional
    public List<FindingVO> scan(Long datasetVersionId, Long tenantId,
                                Long userId, String username) {
        DatasetVersion version = requireVersion(datasetVersionId, tenantId);
        List<FindingCandidate> candidates = compute(datasetVersionId);
        findingMapper.update(null, Wrappers.<Finding>lambdaUpdate()
                .set(Finding::getDeleteFlag, true)
                .set(Finding::getUpdatedAt, LocalDateTime.now())
                .eq(Finding::getDatasetVersionId, datasetVersionId)
                .eq(Finding::getTenantId, tenantId)
                .eq(Finding::getDeleteFlag, false));

        String period = period(version);
        List<FindingVO> result = new ArrayList<>();
        for (FindingCandidate item : candidates) {
            BigDecimal risk = item.getAmount().abs();
            Finding finding = new Finding();
            finding.setTenantId(tenantId);
            finding.setDatasetVersionId(datasetVersionId);
            finding.setRuleId(item.getRuleId());
            finding.setPeriod(period);
            finding.setObjectKey(item.getObjectKey());
            finding.setObservedValue(item.getAmount());
            finding.setAmountAtRisk(risk);
            finding.setStatus(STATUS_PENDING);
            finding.setCauseStatus(CAUSE_UNCONFIRMED);
            finding.setExplanation(explanation(item.getRuleId()));
            finding.setFollowUp(followUp(item.getRuleId()));
            findingMapper.insert(finding);

            Evidence evidence = new Evidence();
            evidence.setTenantId(tenantId);
            evidence.setFindingId(finding.getId());
            evidence.setSourceTable(SOURCE_TABLE);
            evidence.setSourceKey("{\"row_no\":" + item.getRowNo() + "}");
            evidence.setSourceObject("row:" + item.getRowNo());
            evidence.setQueryRef(item.getRuleId());
            evidence.setObjectType(objectType(item.getRuleId()));
            evidence.setObjectKey(item.getObjectKey());
            evidence.setRecalculation(recalculation(item));
            evidenceMapper.insert(evidence);

            result.add(new FindingVO(finding.getId(), item.getRuleId(), item.getObjectKey(),
                    risk, STATUS_PENDING, null, null, null, null));
        }
        return result;
    }

    @Transactional
    public FindingVO updateStatus(Long id, String status, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("findingId and tenant are required");
        }
        String normalized = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported finding status: " + status);
        }
        Finding finding = findingMapper.selectOne(Wrappers.<Finding>lambdaQuery()
                .eq(Finding::getId, id)
                .eq(Finding::getTenantId, tenantId)
                .eq(Finding::getDeleteFlag, false));
        if (finding == null) {
            throw new IllegalArgumentException("finding not found");
        }
        finding.setStatus(normalized);
        finding.setUpdatedAt(LocalDateTime.now());
        findingMapper.updateById(finding);
        return toVO(finding);
    }

    public FindingVO assign(Long id, FindingAssignmentDTO request, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("findingId and tenant are required");
        }
        Finding finding = findingMapper.selectOne(Wrappers.<Finding>lambdaQuery()
                .eq(Finding::getId, id)
                .eq(Finding::getTenantId, tenantId)
                .eq(Finding::getDeleteFlag, false));
        if (finding == null) {
            throw new IllegalArgumentException("finding not found");
        }
        finding.setOwnerName(request == null ? null : request.ownerName());
        finding.setOwnerDepartment(request == null ? null : request.ownerDepartment());
        finding.setDueDate(request == null ? null : request.dueDate());
        finding.setUpdatedAt(LocalDateTime.now());
        findingMapper.updateById(finding);
        return toVO(finding);
    }

    public List<EvidenceVO> evidence(Long findingId, Long tenantId) {
        if (findingId == null || tenantId == null) {
            throw new IllegalArgumentException("findingId and tenant are required");
        }
        return evidenceMapper.selectList(Wrappers.<Evidence>lambdaQuery()
                        .eq(Evidence::getFindingId, findingId)
                        .eq(Evidence::getTenantId, tenantId)
                        .eq(Evidence::getDeleteFlag, false)
                        .orderByAsc(Evidence::getId))
                .stream()
                .map(item -> new EvidenceVO(item.getId(), item.getSourceTable(),
                        item.getSourceObject(), item.getQueryRef(), item.getObjectType(),
                        item.getObjectKey(), item.getRecalculation(), item.getCreatedAt()))
                .toList();
    }

    private List<FindingCandidate> compute(Long datasetVersionId) {
        String orderField = physicalColumn(FIELD_ORDER_LINE, datasetVersionId).orElse(null);
        List<FindingCandidate> candidates = new ArrayList<>();
        addNegative(candidates, datasetVersionId, FIELD_CONTRIBUTION, RULE_D01, orderField);
        addNegative(candidates, datasetVersionId, FIELD_GROSS_PROFIT, RULE_D02, orderField);
        addOverdue(candidates, datasetVersionId, orderField);
        addFirstPassYield(candidates, datasetVersionId, orderField);
        addMaterialOverStandard(candidates, datasetVersionId, orderField);
        addObsoleteInventory(candidates, datasetVersionId, orderField);
        return candidates;
    }

    private void addNegative(List<FindingCandidate> candidates, Long datasetVersionId,
                             String semanticField, String ruleId, String orderField) {
        Optional<String> physical = physicalColumn(semanticField, datasetVersionId);
        if (physical.isEmpty()) {
            return;
        }
        List<FindingCandidate> rows = datasetRowMapper.selectNegative(
                physical.get(), orderField, datasetVersionId, MAX_FINDINGS);
        for (FindingCandidate row : rows) {
            row.setRuleId(ruleId);
            normalize(row);
            candidates.add(row);
        }
    }

    private void addOverdue(List<FindingCandidate> candidates, Long datasetVersionId,
                            String orderField) {
        Optional<String> amount = physicalColumn(FIELD_RECEIVABLE, datasetVersionId);
        Optional<String> days = physicalColumn(FIELD_OVERDUE_DAYS, datasetVersionId);
        if (amount.isEmpty() || days.isEmpty()) {
            return;
        }
        List<FindingCandidate> rows = datasetRowMapper.selectPositiveWithFlag(
                amount.get(), days.get(), orderField, datasetVersionId, MAX_FINDINGS);
        for (FindingCandidate row : rows) {
            row.setRuleId(RULE_D06);
            normalize(row);
            candidates.add(row);
        }
    }

    private void addFirstPassYield(List<FindingCandidate> candidates, Long datasetVersionId,
                                   String orderField) {
        Optional<String> first = physicalColumn(FIELD_FIRST_PASS_QTY, datasetVersionId);
        Optional<String> inspected = physicalColumn(FIELD_INSPECTED_QTY, datasetVersionId);
        Optional<String> batch = physicalColumn(FIELD_PRODUCTION_BATCH, datasetVersionId);
        if (first.isEmpty() || inspected.isEmpty()) {
            return;
        }
        String groupField = batch.orElse(orderField);
        if (!StringUtils.hasText(groupField)) {
            return;
        }
        for (MetricBreakdownVO.Row row : datasetRowMapper.groupedRatio(
                first.get(), inspected.get(), groupField, datasetVersionId, MAX_FINDINGS)) {
            BigDecimal inspectedQty = row.denominator() == null
                    ? BigDecimal.ZERO : row.denominator();
            BigDecimal firstPassQty = row.numerator() == null
                    ? BigDecimal.ZERO : row.numerator();
            if (inspectedQty.compareTo(BigDecimal.ZERO) > 0
                    && firstPassQty.compareTo(inspectedQty.multiply(FPY_THRESHOLD)) < 0) {
                candidates.add(candidate(RULE_D03, row.objectKey(),
                        inspectedQty.subtract(firstPassQty)));
            }
        }
    }

    private void addMaterialOverStandard(List<FindingCandidate> candidates,
                                         Long datasetVersionId, String orderField) {
        Optional<String> material = physicalColumn(FIELD_MATERIAL_COST, datasetVersionId);
        Optional<String> standard = physicalColumn(FIELD_STANDARD_MATERIAL_COST, datasetVersionId);
        if (material.isEmpty() || standard.isEmpty() || !StringUtils.hasText(orderField)) {
            return;
        }
        for (MetricBreakdownVO.Row row : datasetRowMapper.groupedRatio(
                material.get(), standard.get(), orderField, datasetVersionId, MAX_FINDINGS)) {
            BigDecimal actual = row.numerator() == null ? BigDecimal.ZERO : row.numerator();
            BigDecimal baseline = row.denominator() == null ? BigDecimal.ZERO : row.denominator();
            BigDecimal limit = baseline.multiply(BigDecimal.ONE.add(MATERIAL_DELTA_THRESHOLD));
            if (baseline.compareTo(BigDecimal.ZERO) > 0 && actual.compareTo(limit) > 0) {
                candidates.add(candidate(RULE_D04, row.objectKey(), actual.subtract(baseline)));
            }
        }
    }

    private void addObsoleteInventory(List<FindingCandidate> candidates,
                                      Long datasetVersionId, String orderField) {
        Optional<String> quantity = physicalColumn(FIELD_REMAINING_QTY, datasetVersionId);
        Optional<String> status = physicalColumn(FIELD_DEMAND_STATUS, datasetVersionId);
        if (quantity.isEmpty() || status.isEmpty()) {
            return;
        }
        List<FindingCandidate> rows = datasetRowMapper.selectPositiveWithTextFlagLike(
                quantity.get(), status.get(), OBSOLETE_DEMAND_PATTERN, orderField,
                datasetVersionId, MAX_FINDINGS);
        for (FindingCandidate row : rows) {
            row.setRuleId(RULE_D05);
            normalize(row);
            candidates.add(row);
        }
    }

    private static FindingCandidate candidate(String ruleId, String objectKey,
                                              BigDecimal amount) {
        FindingCandidate candidate = new FindingCandidate();
        candidate.setRuleId(ruleId);
        candidate.setObjectKey(objectKey);
        candidate.setAmount(amount);
        return candidate;
    }

    private static void normalize(FindingCandidate row) {
        if (!StringUtils.hasText(row.getObjectKey())) {
            row.setObjectKey("row_" + row.getRowNo());
        }
        if (row.getAmount() == null) {
            row.setAmount(BigDecimal.ZERO);
        }
    }

    private static String objectType(String ruleId) {
        return switch (ruleId) {
            case RULE_D03 -> FIELD_PRODUCTION_BATCH;
            case RULE_D05 -> "inventory_lot";
            default -> FIELD_ORDER_LINE;
        };
    }

    private static String recalculation(FindingCandidate item) {
        BigDecimal amount = item.getAmount() == null ? BigDecimal.ZERO : item.getAmount();
        return "{\"observedValue\":" + amount.toPlainString() + ",\"baselineValue\":0}";
    }

    private static String explanation(String ruleId) {
        return switch (ruleId) {
            case RULE_D02 -> "Negative gross profit. Check cost allocation and discount approval.";
            case RULE_D03 -> "First pass yield is below threshold. Check defect layers and rework.";
            case RULE_D04 -> "Material cost exceeds standard. Check price variance and usage.";
            case RULE_D05 -> "Obsolete material remains in stock. Assess substitution and disposal.";
            case RULE_D06 -> "Receivable is overdue. Confirm collection status and customer risk.";
            default -> "Negative contribution. Verify quote approval, cost allocation and channel fees.";
        };
    }

    private static String followUp(String ruleId) {
        return switch (ruleId) {
            case RULE_D02 -> "Recheck cost and price records before adjusting the quote.";
            case RULE_D03 -> "Compare batch, process version and incoming material evidence.";
            case RULE_D04 -> "Recheck price agreements, BOM usage and yield before action.";
            case RULE_D05 -> "Check BOM validity, substitution approval and disposal conditions.";
            case RULE_D06 -> "Contact the owner and record a collection plan.";
            default -> "Recheck the source documents before proposing a price or cost action.";
        };
    }

    private DatasetVersion requireVersion(Long datasetVersionId, Long tenantId) {
        if (datasetVersionId == null || tenantId == null) {
            throw new IllegalArgumentException("datasetVersionId and tenant are required");
        }
        DatasetVersion version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, datasetVersionId)
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        return version;
    }

    private static String period(DatasetVersion version) {
        return version.getAsOf() == null ? PERIOD_UNKNOWN
                : version.getAsOf().toString().substring(0, 7);
    }

    private Optional<String> physicalColumn(String semanticField, Long datasetVersionId) {
        FieldMapping mapping = fieldMappingMapper.selectOne(Wrappers.<FieldMapping>lambdaQuery()
                .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                .eq(FieldMapping::getSemanticField, semanticField)
                .eq(FieldMapping::getDeleteFlag, false)
                .last("LIMIT 1"));
        return mapping == null ? Optional.empty() : Optional.of(mapping.getPhysicalColumn());
    }

    private static FindingVO toVO(Finding finding) {
        BigDecimal amount = finding.getAmountAtRisk() == null
                ? BigDecimal.ZERO : finding.getAmountAtRisk();
        return new FindingVO(finding.getId(), finding.getRuleId(), finding.getObjectKey(),
                amount, finding.getStatus(), finding.getOwnerDepartment(),
                finding.getOwnerName(), finding.getDueDate(), finding.getCreatedAt());
    }
}

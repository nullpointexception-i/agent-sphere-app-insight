package com.buukle.agent.insight.module.finding.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.FindingCandidate;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.finding.dto.EvidenceVO;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.entity.Evidence;
import com.buukle.agent.insight.module.finding.entity.Finding;
import com.buukle.agent.insight.module.finding.mapper.EvidenceMapper;
import com.buukle.agent.insight.module.finding.mapper.FindingMapper;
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
        requireVersion(datasetVersionId, tenantId);
        List<Finding> persisted = findingMapper.selectList(Wrappers.<Finding>lambdaQuery()
                .eq(Finding::getDatasetVersionId, datasetVersionId)
                .eq(Finding::getTenantId, tenantId)
                .eq(Finding::getDeleteFlag, false)
                .orderByAsc(Finding::getId));
        if (!persisted.isEmpty()) {
            return persisted.stream().map(FindingService::toVO).toList();
        }
        return compute(datasetVersionId).stream()
                .map(item -> new FindingVO(null, item.getRuleId(), item.getObjectKey(),
                        item.getAmount().abs(), STATUS_PENDING))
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
            evidenceMapper.insert(evidence);

            result.add(new FindingVO(finding.getId(), item.getRuleId(), item.getObjectKey(),
                    risk, STATUS_PENDING));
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
                        item.getSourceObject(), item.getQueryRef()))
                .toList();
    }

    private List<FindingCandidate> compute(Long datasetVersionId) {
        String orderField = physicalColumn(FIELD_ORDER_LINE, datasetVersionId).orElse(null);
        List<FindingCandidate> candidates = new ArrayList<>();
        addNegative(candidates, datasetVersionId, FIELD_CONTRIBUTION, RULE_D01, orderField);
        addNegative(candidates, datasetVersionId, FIELD_GROSS_PROFIT, RULE_D02, orderField);
        addOverdue(candidates, datasetVersionId, orderField);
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

    private static void normalize(FindingCandidate row) {
        if (!StringUtils.hasText(row.getObjectKey())) {
            row.setObjectKey("row_" + row.getRowNo());
        }
        if (row.getAmount() == null) {
            row.setAmount(BigDecimal.ZERO);
        }
    }

    private static String explanation(String ruleId) {
        return switch (ruleId) {
            case RULE_D02 -> "Negative gross profit. Check cost allocation and discount approval.";
            case RULE_D06 -> "Receivable is overdue. Confirm collection status and customer risk.";
            default -> "Negative contribution. Verify quote approval, cost allocation and channel fees.";
        };
    }

    private static String followUp(String ruleId) {
        return switch (ruleId) {
            case RULE_D02 -> "Recheck cost and price records before adjusting the quote.";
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
                amount, finding.getStatus());
    }
}

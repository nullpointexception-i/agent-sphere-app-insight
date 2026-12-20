package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.CostGroup;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.ManufacturingCostRow;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.mapper.ManufacturingCostMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/** Groups only the selected manufacturing-cost source by its reviewed product field. */
@Service
@RequiredArgsConstructor
public class CostGroupingService {
    public static final String PRODUCT_CODE = "product_code";
    private static final List<String> REQUIRED = List.of(
            PRODUCT_CODE, "material_cost", "labor_cost", "manufacturing_overhead");
    private final FieldMappingService mappings;
    private final ManufacturingCostMapper ledger;

    public Long sourceId(Long tenant, DatasetVersionVO release) {
        Source source = ManufacturingCostService.source(release);
        return source == null || !hasCompleteFields(tenant, source.id()) ? null : source.id();
    }

    public List<String> dimensions(Long tenant, DatasetVersionVO release) {
        Long source = sourceId(tenant, release);
        if (source == null || !completeGroups(tenant, release, source)) return List.of();
        return List.of(PRODUCT_CODE);
    }

    public List<CostGroup> groups(Long tenant, DatasetVersionVO release, String dimension) {
        if (!PRODUCT_CODE.equals(dimension)) throw new IllegalArgumentException("invalid cost dimension");
        Long source = requireSource(tenant, release);
        return ledger.groups(tenant, source, release.asOf());
    }

    public List<ManufacturingCostRow> rows(Long tenant, DatasetVersionVO release, String dimension,
                                           String key, long offset, int size) {
        if (!PRODUCT_CODE.equals(dimension) || !StringUtils.hasText(key)) {
            throw new IllegalArgumentException("invalid cost group");
        }
        return ledger.rowsByProduct(tenant, requireSource(tenant, release), release.asOf(), key, offset, size);
    }

    private Long requireSource(Long tenant, DatasetVersionVO release) {
        Long source = sourceId(tenant, release);
        if (source == null) throw new IllegalArgumentException("cost version not selected");
        return source;
    }

    private boolean hasCompleteFields(Long tenant, Long source) {
        var fields = mappings.list(source, tenant).stream()
                .filter(field -> !field.pii() && field.semanticField().equals(field.physicalColumn()))
                .map(FieldMappingVO::semanticField).toList();
        return fields.containsAll(REQUIRED);
    }

    private boolean completeGroups(Long tenant, DatasetVersionVO release, Long source) {
        var sourceInfo = ManufacturingCostService.source(release);
        var groups = ledger.groups(tenant, source, release.asOf());
        return sourceInfo != null && !groups.isEmpty()
                && groups.stream().allMatch(group -> StringUtils.hasText(group.productCode())
                        && group.materialCost() != null && group.laborCost() != null
                        && group.manufacturingOverhead() != null && group.rowCount() > 0)
                && groups.stream().mapToLong(CostGroup::rowCount).sum() == sourceInfo.rowCount();
    }
}

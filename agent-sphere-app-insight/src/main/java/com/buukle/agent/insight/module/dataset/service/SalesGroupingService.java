package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.dto.PaidOrderRow;
import com.buukle.agent.insight.module.dataset.dto.PaidSalesGroup;
import com.buukle.agent.insight.module.dataset.mapper.PaidSalesMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

import static com.buukle.agent.insight.module.dataset.service.PaidSalesService.PAID_STATUSES;

/** The sales sheet is always resolved from the selected release, never from the newest import. */
@Service
@RequiredArgsConstructor
public class SalesGroupingService {
    public static final List<String> DIMENSIONS = List.of("product_code", "sales_channel");
    private static final List<String> REQUIRED = List.of("order_no", "gross_gmv", "refund_amount");
    private final FieldMappingService mappings;
    private final PaidSalesMapper rows;

    public Long sourceId(DatasetVersionVO release) {
        if (release.sources().isEmpty()) {
            return MonthlyReleaseService.SALES.equals(release.tableType()) ? release.id() : null;
        }
        return release.sources().stream().filter(source -> MonthlyReleaseService.SALES.equals(source.tableType()))
                .map(Source::id).findFirst().orElse(null);
    }

    public List<PaidSalesGroup> groups(Long tenant, DatasetVersionVO release, String dimension) {
        if (!DIMENSIONS.contains(dimension)) throw new IllegalArgumentException("invalid sales dimension");
        return rows.groups(tenant, sourceId(release), release.asOf(), PAID_STATUSES, dimension);
    }

    public List<PaidOrderRow> orders(Long tenant, DatasetVersionVO release, String dimension, String key) {
        if (!DIMENSIONS.contains(dimension)) throw new IllegalArgumentException("invalid sales dimension");
        return rows.orders(tenant, sourceId(release), release.asOf(), PAID_STATUSES, dimension, key);
    }

    public List<String> dimensions(Long tenant, DatasetVersionVO release) {
        Long sourceId = sourceId(release);
        if (sourceId == null) return List.of();
        var fields = mappings.list(sourceId, tenant).stream()
                .filter(field -> !field.pii() && field.semanticField().equals(field.physicalColumn()))
                .map(FieldMappingVO::semanticField).toList();
        if (!fields.containsAll(REQUIRED)) return List.of();
        return DIMENSIONS.stream().filter(fields::contains)
                .filter(key -> rows.complete(tenant, sourceId, release.asOf(), PAID_STATUSES, key)).toList();
    }
}

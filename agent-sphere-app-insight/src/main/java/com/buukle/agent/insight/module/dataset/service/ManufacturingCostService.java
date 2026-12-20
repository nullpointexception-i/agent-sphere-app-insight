package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.CostComponents;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.ManufacturingCostRow;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.mapper.ManufacturingCostMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** The cost source is always resolved from the requested release, including historical releases. */
@Service
@RequiredArgsConstructor
public class ManufacturingCostService {
    private final ManufacturingCostMapper ledger;

    public CostComponents summarize(Long tenant, DatasetVersionVO release) {
        Source source = source(release);
        if (source == null) return null;
        return ledger.summarize(tenant, source.id(), release.asOf(), source.rowCount());
    }

    public List<ManufacturingCostRow> rows(Long tenant, DatasetVersionVO release, long offset, int size) {
        Source source = source(release);
        if (source == null) throw new IllegalArgumentException("cost version not selected");
        return ledger.rows(tenant, source.id(), release.asOf(), offset, size);
    }

    public static Source source(DatasetVersionVO release) {
        return release.sources().stream().filter(item -> MonthlyReleaseService.COST.equals(item.tableType()))
                .findFirst().orElse(null);
    }
}

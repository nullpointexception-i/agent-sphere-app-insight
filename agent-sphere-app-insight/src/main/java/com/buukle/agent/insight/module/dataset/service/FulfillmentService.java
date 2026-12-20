package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.FulfillmentFields;
import com.buukle.agent.insight.module.dataset.dto.MonthlyReleaseVO.Source;
import com.buukle.agent.insight.module.dataset.mapper.FulfillmentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Resolves each measure against its own reviewed table, never against a representative sheet. */
@Service
@RequiredArgsConstructor
public class FulfillmentService {
    private final FulfillmentMapper mapper;

    public FulfillmentFields summarize(Long tenant, DatasetVersionVO release, Source source) {
        if (!release.sources().contains(source) || !(MonthlyReleaseService.INVENTORY.equals(source.tableType())
                || MonthlyReleaseService.PICKING.equals(source.tableType()))) {
            throw new IllegalArgumentException("select a fulfillment source in this release");
        }
        return mapper.summarize(tenant, source.id(), release.asOf(), source.tableType(), source.rowCount());
    }
}

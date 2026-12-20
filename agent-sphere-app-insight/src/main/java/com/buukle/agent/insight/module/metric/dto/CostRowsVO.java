package com.buukle.agent.insight.module.metric.dto;

import com.buukle.agent.insight.module.dataset.dto.ManufacturingCostRow;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;

import java.time.LocalDate;
import java.util.List;

/** Authorized online evidence only; raw rows are never part of MetricBasis or a report snapshot. */
public record CostRowsVO(Long resultId, String period, LocalDate asOf, Long datasetVersionId, Long costVersionId,
                         ImportSourceVO source, long total, int page, int size, List<ManufacturingCostRow> rows) {}

package com.buukle.agent.insight.module.metric.dto;

import com.buukle.agent.insight.module.dataset.dto.ExpenseRow;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;

import java.time.LocalDate;
import java.util.List;

public record ExpenseRowsVO(Long resultId, String period, LocalDate asOf, Long datasetVersionId,
                            String component, Long sourceVersionId, ImportSourceVO source,
                            long total, int page, int size, List<ExpenseRow> rows) {}

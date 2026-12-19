package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;
import java.util.List;

/** Both the selection and its comparison to the preceding release are frozen at confirmation. */
public record MonthlyReleaseVO(Long datasetVersionId, String version, String period, Long baseVersionId,
                               List<Source> sources, List<String> missing) {
    public record Source(Long id, String version, String tableType, long rowCount, BigDecimal amount,
                         Long batchId, Long fileId, String fileName, String sheetName,
                         Long rowDelta, BigDecimal amountDelta, boolean carried) {
        public Source comparedWith(Source previous) {
            return new Source(id, version, tableType, rowCount, amount, batchId, fileId, fileName, sheetName,
                    previous == null ? null : rowCount - previous.rowCount(),
                    previous == null ? null : amount.subtract(previous.amount()),
                    previous != null && id.equals(previous.id()));
        }
    }

    public record Review(String period, List<String> periods, List<String> tableTypes, MonthlyReleaseVO current,
                         List<Source> candidates, List<Long> history) {}
}

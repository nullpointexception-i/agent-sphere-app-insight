package com.buukle.agent.insight.module.datasource.dto;

import java.math.BigDecimal;
import java.util.List;

/** Preview of an uploaded workbook: headers, sample rows and inferred column types. */
public record WorkbookPreviewVO(
        String fileName,
        List<SheetPreviewVO> sheets,
        SalesPreview sales, CostSummary costSummary, List<FinanceSummary> financeSummaries,
        List<FulfillmentSummary> fulfillmentSummaries) {

    public record FinanceSummary(String period, int rowCount, BigDecimal amount, List<Integer> sourceRows) {}

    public WorkbookPreviewVO(String fileName, List<SheetPreviewVO> sheets, SalesPreview sales) {
        this(fileName, sheets, sales, null);
    }

    public WorkbookPreviewVO(String fileName, List<SheetPreviewVO> sheets, SalesPreview sales, CostSummary costSummary) {
        this(fileName, sheets, sales, costSummary, List.of(), List.of());
    }

    public record FulfillmentSummary(String period, int rowCount, java.util.Map<String, BigDecimal> totals,
                                     List<Integer> sourceRows) {
    }

    public record CostSummary(String period, int rowCount, BigDecimal materialCost,
                              BigDecimal laborCost, BigDecimal manufacturingOverhead,
                              List<Integer> sourceRows) {
    }

    public record SalesPreview(boolean suggested, boolean reused, List<String> sheetNames, SalesMapping mapping,
                               List<Issue> issues, SalesSummary summary, BusinessDateReview businessDate,
                               List<SalesSummary> monthlySummaries) {
        public SalesPreview {
            monthlySummaries = monthlySummaries == null ? List.of() : List.copyOf(monthlySummaries);
        }

        public SalesPreview(boolean suggested, boolean reused, List<String> sheetNames, SalesMapping mapping,
                            List<Issue> issues, SalesSummary summary, BusinessDateReview businessDate) {
            this(suggested, reused, sheetNames, mapping, issues, summary, businessDate,
                    summary == null ? List.of() : List.of(summary));
        }

        public SalesPreview(boolean suggested, boolean reused, List<String> sheetNames, SalesMapping mapping,
                            List<Issue> issues, SalesSummary summary) {
            this(suggested, reused, sheetNames, mapping, issues, summary, null);
        }
    }

    public record Issue(String code, String field, Integer row, String reason) {
        public Issue(String code, String field, Integer row) {
            this(code, field, row, null);
        }
    }

    public record SalesSummary(String period, int rowCount, BigDecimal grossGmv,
                               BigDecimal refundAmount, List<Integer> sourceRows) {
    }

    public record SheetPreviewVO(
            String name,
            int rowCount,
            List<String> headers,
            List<List<String>> rows,
            List<ColumnPreviewVO> columns) {
    }

    public record ColumnPreviewVO(
            String name,
            String type,
            List<String> sampleValues) {
    }
}

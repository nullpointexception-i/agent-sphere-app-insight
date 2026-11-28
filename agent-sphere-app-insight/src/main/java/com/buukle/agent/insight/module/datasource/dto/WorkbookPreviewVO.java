package com.buukle.agent.insight.module.datasource.dto;

import java.util.List;

/** Preview of an uploaded workbook: headers, sample rows and inferred column types. */
public record WorkbookPreviewVO(
        String fileName,
        List<SheetPreviewVO> sheets) {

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

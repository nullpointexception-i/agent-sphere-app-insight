package com.buukle.agent.insight.module.datasource.dto;

/** The workbook and worksheet of a single imported dataset version, without local paths. */
public record ImportSourceVO(String fileName, String sheetName) {
    public ImportSourceVO {
        if (fileName != null) {
            fileName = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1);
        }
    }
}

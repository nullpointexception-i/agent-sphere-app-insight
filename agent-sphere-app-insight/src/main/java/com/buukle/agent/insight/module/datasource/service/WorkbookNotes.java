package com.buukle.agent.insight.module.datasource.service;

import java.util.regex.Pattern;

/**
 * Single remark/subtotal-row rule shared by workbook readers and the business-date
 * resolver, so a totals row is never imported as data nor counted as a dated row.
 */
final class WorkbookNotes {

    private static final Pattern NOTE = Pattern.compile(
            "^(?:说明|备注|注|.*(?:小计|合计|总计|汇总|subtotal|total|grand total|note))(?:$|[：:\\s].*)$",
            Pattern.CASE_INSENSITIVE);

    private WorkbookNotes() {
    }

    static boolean matches(String value) {
        return NOTE.matcher(value).matches();
    }
}

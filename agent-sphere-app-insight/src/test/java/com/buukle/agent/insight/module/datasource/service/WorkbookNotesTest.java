package com.buukle.agent.insight.module.datasource.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pins the single remark/subtotal-row rule shared by all workbook readers. */
class WorkbookNotesTest {

    @Test
    void recognizesRemarkAndSubtotalRowsInBothLanguages() {
        for (String note : new String[]{
                "说明", "备注：含退款", "注", "月度合计", "小计", "总计", "汇总",
                "subtotal", "Total", "grand total", "note: revised", "本月 subtotal 汇总"}) {
            assertTrue(WorkbookNotes.matches(note), "should be a note row: " + note);
        }
    }

    @Test
    void keepsOrdinaryDataRows() {
        for (String data : new String[]{
                "ORDER-1", "product_code", "13.25", "totalizer-9000", "keynote123"}) {
            assertFalse(WorkbookNotes.matches(data), "should stay a data row: " + data);
        }
    }
}

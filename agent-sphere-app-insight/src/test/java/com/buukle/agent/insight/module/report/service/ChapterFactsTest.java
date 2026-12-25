package com.buukle.agent.insight.module.report.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Presentation tables trim landed floating-point tails without touching precision. */
class ChapterFactsTest {

    @Test
    void tableCellsTrimBinaryTailsButKeepDeliberatePrecision() {
        ChapterFacts.Table table = new ChapterFacts.Table("明细",
                List.of("金额_元", "单耗", "日期", "订单行编码", "数量_台"),
                List.of(List.of("99507.73999999999", "0.4452", "2026-10-17",
                        "SO202610011-01", "78")),
                "");

        assertThat(table.rows().get(0)).containsExactly(
                "99507.74", "0.4452", "2026-10-17", "SO202610011-01", "78");
    }

    @Test
    void tableCellsPassThroughBlankAndNonNumeric() {
        ChapterFacts.Table table = new ChapterFacts.Table("t", List.of("a", "b"),
                List.of(java.util.Arrays.asList(null, "")), "");

        assertThat(table.rows().get(0)).containsExactly(null, "");
    }
}

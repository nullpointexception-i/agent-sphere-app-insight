package com.buukle.agent.insight.module.report.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The CSP allowlists exactly the embedded stylesheet; scripts and external loads stay blocked. */
class ReportDocumentTest {

    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);

    @Test
    void cspHashMatchesTheEmbeddedStylesheetByteForByte() throws Exception {
        String head = ReportDocument.head("销售视角 · 经营月报");
        int start = head.indexOf("<style>") + "<style>".length();
        int end = head.indexOf("</style>");
        String css = head.substring(start, end);
        String hash = Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(css.getBytes(StandardCharsets.UTF_8)));
        assertTrue(head.contains("default-src 'none'; style-src 'sha256-" + hash + "'"));
        assertFalse(head.contains("unsafe-inline"));
        assertFalse(head.contains("<script"));
        assertTrue(head.contains("name=\"viewport\""));
    }

    @Test
    void coverKeepsTheReviewStateMarkerVerbatim() {
        String marker = ReportHtmlExport.draftMarker();
        String cover = ReportDocument.cover("经营月报", "销售视角 · 经营月报", "业务月 2026-11",
                List.of("月度数据版本 v1"), marker);
        assertTrue(cover.contains(marker));
        String reviewed = ReportHtmlExport.withReviewState(cover, "REVIEWED");
        assertTrue(reviewed.contains("月报待发布"));
    }

    @Test
    void tocNumbersAndAnchorsEverySection() {
        String toc = ReportDocument.toc(List.of("收入与预算", "销售复盘"), COPY);
        assertTrue(toc.contains("href=\"#s1\""));
        assertTrue(toc.contains("href=\"#s2\""));
        assertTrue(toc.contains(">01<"));
        assertTrue(toc.contains(">02<"));
    }

    @Test
    void escapesUntrustedTextInViewAndGapBlocks() {
        String view = ReportDocument.view("核算事实", "<script>alert(1)</script>");
        assertFalse(view.contains("<script"));
        assertTrue(view.contains("&lt;script&gt;"));
        String gap = ReportDocument.gap("章节撰写失败", "AS_INVALID_BODY", COPY);
        assertTrue(gap.contains("内容缺口"));
        assertTrue(gap.contains("AS_INVALID_BODY"));
        assertEquals(ReportDocument.sectionClose(), "</section>");
    }
}

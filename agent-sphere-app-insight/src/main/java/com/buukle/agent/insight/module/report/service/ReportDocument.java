package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.entity.Report;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Shared document shell for the monthly report export (spec: monthly-report-restyle).
 * The stylesheet is a classpath resource embedded into a single style element; the CSP
 * allowlists exactly that element via its SHA-256 hash, so no unsafe-inline is needed
 * and scripts, images and external loads stay blocked (ADR 0002).
 */
final class ReportDocument {

    record Kpi(String label, String value, String deltaText, String deltaClass) { }

    private static final String CSS_RESOURCE = "/report/monthly-report.css";
    private static final String CSS = loadCss();
    private static final String CSP = "default-src 'none'; style-src 'sha256-" + sha256(CSS) + "'";
    private static final String SECTION_ID_PREFIX = "s";
    private static final int COVER_FACT_LIMIT = 6;

    private ReportDocument() {
    }

    static String head(String title) {
        return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">"
                + "<meta http-equiv=\"Content-Security-Policy\" content=\"" + CSP + "\">"
                + "<title>" + escape(title) + "</title><style>" + CSS + "</style></head><body>";
    }

    /** The state marker paragraph is injected verbatim; ReportHtmlExport rewrites its content. */
    static String cover(String kicker, String title, String subtitle, List<String> facts, String stateMarker) {
        StringBuilder html = new StringBuilder("<header class=\"cover\"><div class=\"kicker\">")
                .append(escape(kicker)).append("</div><h1>").append(escape(title)).append("</h1><h2>")
                .append(escape(subtitle)).append("</h2><div class=\"sub\">");
        facts.stream().limit(COVER_FACT_LIMIT).forEach(fact -> html.append("<span>").append(escape(fact)).append("</span>"));
        return html.append("</div><div class=\"state\">").append(stateMarker)
                .append("</div><div class=\"rule\"></div></header>").toString();
    }

    static String toc(List<String> titles, ResourceBundle copy) {
        StringBuilder html = new StringBuilder("<nav class=\"toc\"><h3>")
                .append(escape(copy.getString("toc.title"))).append("</h3><ol>");
        for (int i = 0; i < titles.size(); i++) {
            html.append("<li><a href=\"#").append(SECTION_ID_PREFIX).append(i + 1).append("\"><span class=\"no\">")
                    .append(number(i + 1)).append("</span>").append(escape(titles.get(i))).append("</a></li>");
        }
        return html.append("</ol></nav>").toString();
    }

    static String sectionOpen(int number, String title) {
        return "<section id=\"" + SECTION_ID_PREFIX + number + "\"><div class=\"sec-head\"><span class=\"no\">"
                + number(number) + "</span><h2>" + escape(title) + "</h2></div>";
    }

    static String sectionClose() {
        return "</section>";
    }

    static String wrapOpen() {
        return "<div class=\"wrap\">";
    }

    static String wrapClose() {
        return "</div>";
    }

    static String kpis(List<Kpi> cards, String overflowNote) {
        StringBuilder html = new StringBuilder("<div class=\"kpis\">");
        for (Kpi card : cards) {
            html.append("<div class=\"kpi\"><div class=\"label\">").append(escape(card.label()))
                    .append("</div><div class=\"val\">").append(escape(card.value()))
                    .append("</div><div class=\"delta ").append(card.deltaClass()).append("\">")
                    .append(escape(card.deltaText())).append("</div></div>");
        }
        html.append("</div>");
        if (overflowNote != null && !overflowNote.isBlank()) {
            html.append("<p class=\"kpi-note\">").append(escape(overflowNote)).append("</p>");
        }
        return html.toString();
    }

    static String view(String tag, String text) {
        return "<div class=\"view\"><div class=\"tag\">" + escape(tag) + "</div><p>" + escape(text) + "</p></div>";
    }

    static String gap(String text, String code, ResourceBundle copy) {
        return "<div class=\"gap\"><div class=\"tag\">" + escape(copy.getString("gap.title")) + "</div><p>"
                + escape(text) + "</p><p class=\"code\">" + escape(code == null ? "" : code) + "</p></div>";
    }

    static void chartBox(StringBuilder html, String caption, String svg) {
        html.append("<div class=\"chart-box\">").append(svg).append("<div class=\"cap\">")
                .append(escape(caption)).append("</div></div>");
    }

    static String documentEnd() {
        return "</body></html>";
    }

    /** Cover facts come from the frozen snapshot and the report record only; no tenant master data. */
    static List<String> coverFacts(Report report, MonthlySnapshot snapshot, ResourceBundle copy) {
        List<String> facts = new ArrayList<>();
        facts.add(copy.getString("cover.version") + " "
                + (StringUtils.hasText(snapshot.datasetVersion()) ? snapshot.datasetVersion()
                        : "#" + report.getDatasetVersionId()));
        if (StringUtils.hasText(report.getCreatedByName())) {
            facts.add(copy.getString("cover.creator") + " " + report.getCreatedByName());
        }
        if (report.getCreatedAt() != null) {
            facts.add(copy.getString("cover.created") + " " + report.getCreatedAt().toLocalDate());
        }
        return facts;
    }

    static String number(int value) {
        return String.format(Locale.ROOT, "%02d", value);
    }

    static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private static String loadCss() {
        try (InputStream stream = ReportDocument.class.getResourceAsStream(CSS_RESOURCE)) {
            if (stream == null) throw new IllegalStateException("missing report stylesheet resource");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read report stylesheet", e);
        }
    }

    private static String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Base64.getEncoder().encodeToString(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}

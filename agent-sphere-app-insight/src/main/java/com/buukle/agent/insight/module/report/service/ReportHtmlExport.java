package com.buukle.agent.insight.module.report.service;

import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.util.Locale;
import java.util.ResourceBundle;

/** Adds per-download metadata without changing the saved report snapshot. */
final class ReportHtmlExport {

    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);
    private static final String REPORT_STATE_OPEN = "<p data-report-state=\"report\">";
    private static final String REPORT_STATE_CLOSE = "</p>";
    private static final String STATE_DRAFT = "export.draft";
    private static final String STATE_REVIEWED = "export.reviewed";
    private static final String STATE_PUBLISHED = "export.published";
    private static final String STATUS_REVIEWED = "REVIEWED";
    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String REPORTER_ATTRIBUTE = "data-report-export=\"reporter\"";
    private static final String REPORTER_LABEL = COPY.getString("export.reporter");
    private static final int MAX_REPORTER_LENGTH = 120;
    private static final String BODY_END = "</body>";

    private ReportHtmlExport() {
    }

    static String draftMarker() {
        return REPORT_STATE_OPEN + stateLabel(null) + REPORT_STATE_CLOSE;
    }

    static String withReviewState(String html, String reviewStatus) {
        if (!StringUtils.hasText(html)) {
            return html;
        }
        String state = stateLabel(reviewStatus);
        int markerStart = html.indexOf(REPORT_STATE_OPEN);
        if (markerStart < 0) {
            return html;
        }
        int contentStart = markerStart + REPORT_STATE_OPEN.length();
        int markerEnd = html.indexOf(REPORT_STATE_CLOSE, contentStart);
        if (markerEnd < 0) {
            return html;
        }
        return html.substring(0, contentStart) + state + html.substring(markerEnd);
    }

    static String appendReporter(String html, String reporter) {
        if (!StringUtils.hasText(reporter)) {
            return html;
        }
        String name = reporter.trim();
        if (name.length() > MAX_REPORTER_LENGTH) {
            throw new IllegalArgumentException("reporter is too long");
        }
        String footer = "<footer " + REPORTER_ATTRIBUTE + "><p>" + REPORTER_LABEL
                + HtmlUtils.htmlEscape(name) + "</p></footer>";
        if (html == null) {
            return footer;
        }
        int bodyEnd = html.lastIndexOf(BODY_END);
        if (bodyEnd < 0) {
            return html + footer;
        }
        return html.substring(0, bodyEnd) + footer + html.substring(bodyEnd);
    }

    private static String stateLabel(String reviewStatus) {
        String key = STATUS_PUBLISHED.equals(reviewStatus) ? STATE_PUBLISHED
                : STATUS_REVIEWED.equals(reviewStatus) ? STATE_REVIEWED : STATE_DRAFT;
        return "<strong>" + COPY.getString(key) + "</strong>";
    }
}

package com.buukle.agent.insight.module.report.service;

import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Script-free chart renderer (ADR 0002): static inline SVG with recessive gridlines,
 * axis labels and direct value labels. Single series, so no legend; month comparisons
 * have at most three points and render as zero-based vertical bars, never trend lines.
 */
final class SvgCharts {

    record Bar(String label, BigDecimal value) { }

    private static final int WIDTH = 640;
    private static final int MONTH_HEIGHT = 280;
    private static final int MONTH_LEFT = 70;
    private static final int MONTH_RIGHT = 20;
    private static final int MONTH_TOP = 30;
    private static final int MONTH_BOTTOM = 36;
    private static final int RANK_LEFT = 150;
    private static final int RANK_RIGHT = 90;
    private static final int RANK_TOP = 8;
    private static final int RANK_BOTTOM = 8;
    private static final int ROW_HEIGHT = 30;
    private static final int RANK_BAR_HEIGHT = 16;
    private static final int MAX_BAR_WIDTH = 80;
    private static final int CORNER_RADIUS = 4;
    private static final int TICK_TARGET = 4;
    private static final int MAX_TICKS = 12;
    private static final int LABEL_LIMIT = 12;
    private static final String RATIO = "RATIO";
    private static final double EPSILON = 1e-9;

    private SvgCharts() {
    }

    /** Zero-based vertical bars for comparable months; negatives extend below the baseline. */
    static void monthBars(StringBuilder html, String title, List<Bar> bars, String unit, ResourceBundle copy) {
        if (bars.isEmpty()) return;
        double lo = 0;
        double hi = 0;
        for (Bar bar : bars) {
            lo = Math.min(lo, bar.value().doubleValue());
            hi = Math.max(hi, bar.value().doubleValue());
        }
        if (hi - lo < EPSILON) hi = lo + 1;
        double step = niceStep((hi - lo) / TICK_TARGET);
        double tickLo = Math.floor(lo / step) * step;
        double tickHi = Math.ceil(hi / step) * step;
        if (tickHi - tickLo < EPSILON) tickHi = tickLo + step;
        int plotW = WIDTH - MONTH_LEFT - MONTH_RIGHT;
        int plotH = MONTH_HEIGHT - MONTH_TOP - MONTH_BOTTOM;
        html.append("<svg class=\"chart\" role=\"img\" aria-label=\"").append(escape(title))
                .append("\" viewBox=\"0 0 ").append(WIDTH).append(' ').append(MONTH_HEIGHT)
                .append("\" preserveAspectRatio=\"xMidYMid meet\">");
        for (int i = 0; i <= MAX_TICKS; i++) {
            double tick = tickLo + i * step;
            if (tick > tickHi + EPSILON) break;
            int y = y(tick, tickLo, tickHi, plotH);
            html.append("<line class=\"").append(Math.abs(tick) < EPSILON ? "axis" : "grid")
                    .append("\" x1=\"").append(MONTH_LEFT).append("\" y1=\"").append(y)
                    .append("\" x2=\"").append(WIDTH - MONTH_RIGHT).append("\" y2=\"").append(y).append("\"/>")
                    .append("<text class=\"axis-text\" x=\"").append(MONTH_LEFT - 8).append("\" y=\"").append(y + 4)
                    .append("\" text-anchor=\"end\">").append(escape(tickLabel(tick, unit, copy))).append("</text>");
        }
        double band = (double) plotW / bars.size();
        double barW = Math.min(band * 0.55, MAX_BAR_WIDTH);
        int zero = y(0, tickLo, tickHi, plotH);
        for (int i = 0; i < bars.size(); i++) {
            Bar bar = bars.get(i);
            double cx = MONTH_LEFT + band * (i + 0.5);
            int yv = y(bar.value().doubleValue(), tickLo, tickHi, plotH);
            int top = Math.min(zero, yv);
            int height = Math.max(Math.abs(yv - zero), 1);
            String formatted = MetricDisplay.value(bar.value(), unit, copy);
            html.append("<g><title>").append(escape(bar.label())).append(" · ").append(escape(formatted))
                    .append("</title><path class=\"bar\" d=\"")
                    .append(verticalBarPath(cx - barW / 2, top, barW, height, bar.value().signum() >= 0))
                    .append("\"/></g>")
                    .append("<text class=\"value-label\" x=\"").append((int) cx).append("\" y=\"")
                    .append(bar.value().signum() >= 0 ? top - 6 : top + height + 14)
                    .append("\" text-anchor=\"middle\">").append(escape(formatted)).append("</text>")
                    .append("<text class=\"axis-text\" x=\"").append((int) cx).append("\" y=\"")
                    .append(MONTH_TOP + plotH + 20).append("\" text-anchor=\"middle\">")
                    .append(escape(bar.label())).append("</text>");
        }
        html.append("</svg>");
    }

    /** Horizontal bars for ranked groups, sorted by the caller; direct value labels. */
    static void rankingBars(StringBuilder html, String title, List<Bar> bars, String unit, ResourceBundle copy) {
        if (bars.isEmpty()) return;
        double lo = 0;
        double hi = 0;
        for (Bar bar : bars) {
            lo = Math.min(lo, bar.value().doubleValue());
            hi = Math.max(hi, bar.value().doubleValue());
        }
        if (hi - lo < EPSILON) hi = lo + 1;
        int height = RANK_TOP + RANK_BOTTOM + bars.size() * ROW_HEIGHT;
        int plotW = WIDTH - RANK_LEFT - RANK_RIGHT;
        int zero = x(0, lo, hi, plotW);
        html.append("<svg class=\"chart\" role=\"img\" aria-label=\"").append(escape(title))
                .append("\" viewBox=\"0 0 ").append(WIDTH).append(' ').append(height)
                .append("\" preserveAspectRatio=\"xMidYMid meet\">")
                .append("<line class=\"axis\" x1=\"").append(zero).append("\" y1=\"").append(RANK_TOP)
                .append("\" x2=\"").append(zero).append("\" y2=\"").append(height - RANK_BOTTOM).append("\"/>");
        for (int i = 0; i < bars.size(); i++) {
            Bar bar = bars.get(i);
            int cy = RANK_TOP + i * ROW_HEIGHT + ROW_HEIGHT / 2;
            int xv = x(bar.value().doubleValue(), lo, hi, plotW);
            int left = Math.min(zero, xv);
            int width = Math.max(Math.abs(xv - zero), 1);
            String formatted = MetricDisplay.value(bar.value(), unit, copy);
            html.append("<g><title>").append(escape(bar.label())).append(" · ").append(escape(formatted))
                    .append("</title><path class=\"bar\" d=\"")
                    .append(horizontalBarPath(left, cy - RANK_BAR_HEIGHT / 2.0, width, RANK_BAR_HEIGHT,
                            bar.value().signum() >= 0))
                    .append("\"/></g>")
                    .append("<text class=\"axis-text\" x=\"").append(RANK_LEFT - 8).append("\" y=\"").append(cy + 4)
                    .append("\" text-anchor=\"end\">").append(escape(truncate(bar.label()))).append("</text>")
                    .append("<text class=\"value-label\" x=\"").append(bar.value().signum() >= 0 ? xv + 6 : xv - 6)
                    .append("\" y=\"").append(cy + 4).append("\" text-anchor=\"")
                    .append(bar.value().signum() >= 0 ? "start" : "end").append("\">")
                    .append(escape(formatted)).append("</text>");
        }
        html.append("</svg>");
    }

    private static int y(double value, double lo, double hi, int plotH) {
        return MONTH_TOP + (int) Math.round((hi - value) / (hi - lo) * plotH);
    }

    private static int x(double value, double lo, double hi, int plotW) {
        return RANK_LEFT + (int) Math.round((value - lo) / (hi - lo) * plotW);
    }

    private static double niceStep(double raw) {
        double magnitude = Math.pow(10, Math.floor(Math.log10(raw)));
        double normalized = raw / magnitude;
        double nice = normalized <= 1 ? 1 : normalized <= 2 ? 2 : normalized <= 5 ? 5 : 10;
        return nice * magnitude;
    }

    /** Rounds only the data end (away from the zero baseline), per the mark spec. */
    private static String verticalBarPath(double x, int top, double width, int height, boolean positive) {
        double r = Math.min(CORNER_RADIUS, Math.min(height / 2.0, width / 2.0));
        double right = x + width;
        int bottom = top + height;
        if (positive) {
            return "M" + num(x) + " " + bottom + "V" + num(top + r) + "Q" + num(x) + " " + top + " " + num(x + r)
                    + " " + top + "H" + num(right - r) + "Q" + num(right) + " " + top + " " + num(right) + " "
                    + num(top + r) + "V" + bottom + "Z";
        }
        return "M" + num(x) + " " + top + "V" + num(bottom - r) + "Q" + num(x) + " " + bottom + " " + num(x + r)
                + " " + bottom + "H" + num(right - r) + "Q" + num(right) + " " + bottom + " " + num(right) + " "
                + num(bottom - r) + "V" + top + "Z";
    }

    private static String horizontalBarPath(int left, double y, int width, int height, boolean positive) {
        double r = Math.min(CORNER_RADIUS, Math.min(width / 2.0, height / 2.0));
        int right = left + width;
        double bottom = y + height;
        if (positive) {
            return "M" + left + " " + num(y) + "H" + num(right - r) + "Q" + right + " " + num(y) + " " + right
                    + " " + num(y + r) + "V" + num(bottom - r) + "Q" + right + " " + num(bottom) + " "
                    + num(right - r) + " " + num(bottom) + "H" + left + "Z";
        }
        return "M" + right + " " + num(y) + "H" + num(left + r) + "Q" + left + " " + num(y) + " " + left
                + " " + num(y + r) + "V" + num(bottom - r) + "Q" + left + " " + num(bottom) + " " + num(left + r)
                + " " + num(bottom) + "H" + right + "Z";
    }

    private static String num(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String tickLabel(double tick, String unit, ResourceBundle copy) {
        if (RATIO.equals(unit)) return MetricDisplay.percent(BigDecimal.valueOf(tick));
        return new DecimalFormat("#,##0.#", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(tick);
    }

    private static String truncate(String label) {
        if (label.codePointCount(0, label.length()) <= LABEL_LIMIT) return label;
        return label.substring(0, label.offsetByCodePoints(0, LABEL_LIMIT)) + "…";
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}

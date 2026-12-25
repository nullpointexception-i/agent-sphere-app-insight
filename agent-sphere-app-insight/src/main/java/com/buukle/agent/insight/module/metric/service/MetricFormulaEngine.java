package com.buukle.agent.insight.module.metric.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Small, closed expression evaluator for pack metric formulas.
 *
 * <p>Supported grammar: numbers, {@code sum(field)}, {@code sumPaid(field)},
 * {@code countDistinctPaid(field)}, {@code countRepeatBuyers()}, {@code daysInMonth()},
 * {@code metric(CODE)}, {@code target(CODE)}, {@code ratio(a, b[, scale])},
 * {@code round(value, scale)}, parentheses, unary minus, and {@code + - * /}. It is deliberately
 * not a general SQL/script engine: unknown functions, identifiers or operators fail fast.
 */
public final class MetricFormulaEngine {

    private static final MathContext MATH_CONTEXT = MathContext.DECIMAL64;
    private static final int RATIO_SCALE = 6;

    public BigDecimal evaluate(String formula, MetricValueProvider provider) {
        if (formula == null || formula.isBlank()) {
            throw new IllegalArgumentException("metric formula is required");
        }
        if (provider == null) {
            throw new IllegalArgumentException("metric value provider is required");
        }
        Parser parser = new Parser(formula, provider);
        BigDecimal value = parser.expression();
        parser.expectEnd();
        return value;
    }

    /** Data access needed by the evaluator. */
    public interface MetricValueProvider {
        BigDecimal sum(String field);

        /** Returns an aggregate over rows that represent paid orders. */
        default BigDecimal sumPaid(String field) {
            return sum(field);
        }

        /** Returns the number of distinct paid-order keys. */
        default BigDecimal countDistinctPaid(String field) {
            return null;
        }

        /** Buyers with at least two distinct paid order numbers in the selected month. */
        default BigDecimal countRepeatBuyers() {
            return null;
        }

        /** Calendar days in the selected release's business month. */
        default BigDecimal daysInMonth() {
            return null;
        }

        BigDecimal metric(String code);

        /** Returns the confirmed target for one metric in the selected monthly release. */
        default BigDecimal target(String code) {
            return null;
        }

        default void ratioOperands(BigDecimal numerator, BigDecimal denominator) {
            // Only snapshot providers need the operands of a top-level ratio.
        }

        default BigDecimal sumWhere(String field, String flagField, BigDecimal threshold) {
            return null;
        }

        /** Ledger sum over a table's published rows; monthColumn null uses the binding default. */
        default BigDecimal ledgerSum(String table, String field, String monthColumn, String filter) {
            return null;
        }

        /** Ledger row count (or distinct key count) with an optional named filter. */
        default BigDecimal ledgerCount(String table, String field, String monthColumn,
                                       String filter, boolean distinct) {
            return null;
        }

        /** Maximum of per-group numerator/denominator ratios within a table. */
        default BigDecimal ledgerMaxRatio(String table, String numField, String denField,
                                          String monthColumn) {
            return null;
        }

        /** Month-end snapshot value of a field. */
        default BigDecimal ledgerSnapshot(String table, String field, String monthColumn) {
            return null;
        }

        /** Prior month-end snapshot value of a field (opening balance). */
        default BigDecimal ledgerOpening(String table, String field, String monthColumn) {
            return null;
        }

        /** Quarter-to-date sum of a field up to the selected month. */
        default BigDecimal ledgerQtd(String table, String field, String monthColumn) {
            return null;
        }

        /** Distinct sales orders with a sign-off in the selected month. */
        default BigDecimal ledgerDistinctSignedOrders() {
            return null;
        }

        /** Rework labor cost attributed to work-order completion month. */
        default BigDecimal ledgerReworkLabor() {
            return null;
        }

        /** Due-order-line on-time-in-full rate for the promise month. */
        default BigDecimal ledgerDueLineOtif() {
            return null;
        }

        /** On-time sign-off rate for the sign-off month. */
        default BigDecimal ledgerSignOtd() {
            return null;
        }

        /** Whole-order on-time-in-full rate for the latest promise month. */
        default BigDecimal ledgerDueOrderOtif() {
            return null;
        }

        /** Month-end quantity still unsigned for lines promised before month end. */
        default BigDecimal ledgerOverdueUnsignedQty() {
            return null;
        }
    }

    private static final class Parser {

        private final String source;
        private final MetricValueProvider provider;
        private int index;

        private Parser(String source, MetricValueProvider provider) {
            this.source = source;
            this.provider = provider;
        }

        private BigDecimal expression() {
            BigDecimal value = term();
            while (true) {
                skipWhitespace();
                if (consume('+')) {
                    value = add(value, term());
                } else if (consume('-')) {
                    value = subtract(value, term());
                } else {
                    return value;
                }
            }
        }

        private BigDecimal term() {
            BigDecimal value = factor();
            while (true) {
                skipWhitespace();
                if (consume('*')) {
                    value = multiply(value, factor());
                } else if (consume('/')) {
                    value = divide(value, factor());
                } else {
                    return value;
                }
            }
        }

        private BigDecimal factor() {
            skipWhitespace();
            if (consume('-')) {
                BigDecimal value = factor();
                return value == null ? null : value.negate();
            }
            if (consume('+')) {
                return factor();
            }
            if (consume('(')) {
                BigDecimal value = expression();
                expect(')');
                return value;
            }
            if (peek() == '"' || peek() == '\'') {
                throw new IllegalArgumentException("string literals are not allowed in metric formulas");
            }
            if (Character.isDigit(peek()) || peek() == '.') {
                return number();
            }
            return function();
        }

        private BigDecimal function() {
            boolean root = source.substring(0, index).isBlank();
            String name = identifier();
            expect('(');
            BigDecimal value = switch (name) {
                case "sum" -> sumArgument();
                case "sumBy" -> {
                    String[] ref = reference();
                    expect(',');
                    String monthColumn = identifier();
                    yield provider.ledgerSum(ref[0], ref[1], monthColumn, null);
                }
                case "sumIf" -> {
                    String[] ref = reference();
                    expect(',');
                    String filter = identifier();
                    yield provider.ledgerSum(ref[0], ref[1], null, filter);
                }
                case "sumIfBy" -> {
                    String[] ref = reference();
                    expect(',');
                    String filter = identifier();
                    expect(',');
                    String monthColumn = identifier();
                    yield provider.ledgerSum(ref[0], ref[1], monthColumn, filter);
                }
                case "count" -> {
                    String[] ref = reference();
                    yield provider.ledgerCount(ref[0], ref[1], null, null, false);
                }
                case "countIf" -> {
                    String[] ref = reference();
                    expect(',');
                    String filter = identifier();
                    yield provider.ledgerCount(ref[0], ref[1], null, filter, false);
                }
                case "distinct" -> {
                    String[] ref = reference();
                    yield provider.ledgerCount(ref[0], ref[1], null, null, true);
                }
                case "distinctIf" -> {
                    String[] ref = reference();
                    expect(',');
                    String filter = identifier();
                    yield provider.ledgerCount(ref[0], ref[1], null, filter, true);
                }
                case "maxRatio" -> {
                    String[] num = reference();
                    expect(',');
                    String[] den = reference();
                    yield provider.ledgerMaxRatio(num[0], num[1], den[1], null);
                }
                case "snapshot" -> {
                    String[] ref = reference();
                    yield provider.ledgerSnapshot(ref[0], ref[1], null);
                }
                case "opening" -> {
                    String[] ref = reference();
                    yield provider.ledgerOpening(ref[0], ref[1], null);
                }
                case "qtd" -> {
                    String[] ref = reference();
                    yield provider.ledgerQtd(ref[0], ref[1], null);
                }
                case "distinctSignedOrders" -> provider.ledgerDistinctSignedOrders();
                case "reworkLabor" -> provider.ledgerReworkLabor();
                case "dueLineOtif" -> provider.ledgerDueLineOtif();
                case "signOtd" -> provider.ledgerSignOtd();
                case "dueOrderOtif" -> provider.ledgerDueOrderOtif();
                case "overdueUnsignedQty" -> provider.ledgerOverdueUnsignedQty();
                case "pending" -> null;
                case "sumPaid" -> provider.sumPaid(identifier());
                case "countDistinctPaid" -> provider.countDistinctPaid(identifier());
                case "countRepeatBuyers" -> provider.countRepeatBuyers();
                case "daysInMonth" -> provider.daysInMonth();
                case "sumWhere" -> {
                    String field = identifier();
                    expect(',');
                    String flagField = identifier();
                    expect(',');
                    BigDecimal threshold = expression();
                    yield provider.sumWhere(field, flagField, threshold);
                }
                case "metric" -> provider.metric(identifier());
                case "target" -> provider.target(identifier());
                case "ratio" -> {
                    BigDecimal numerator = expression();
                    expect(',');
                    BigDecimal denominator = expression();
                    int scale = consume(',') ? ratioScale() : RATIO_SCALE;
                    if (root && source.substring(index).trim().equals(")")) {
                        provider.ratioOperands(numerator, denominator);
                    }
                    yield ratio(numerator, denominator, scale);
                }
                case "round" -> {
                    BigDecimal valueToRound = expression();
                    expect(',');
                    BigDecimal scale = expression();
                    yield round(valueToRound, scale);
                }
                default -> throw new IllegalArgumentException(
                        "unsupported metric function: " + name);
            };
            expect(')');
            return value;
        }

        private BigDecimal sumArgument() {
            String ref = identifier();
            int dot = ref.indexOf('.');
            if (dot > 0) {
                return provider.ledgerSum(ref.substring(0, dot), ref.substring(dot + 1), null, null);
            }
            return provider.sum(ref);
        }

        /** Reads a table-qualified field reference {@code table.field}. */
        private String[] reference() {
            String ref = identifier();
            int dot = ref.indexOf('.');
            if (dot <= 0 || dot == ref.length() - 1) {
                throw new IllegalArgumentException("expected table.field reference: " + ref);
            }
            return new String[]{ref.substring(0, dot), ref.substring(dot + 1)};
        }

        private BigDecimal number() {
            int start = index;
            while (index < source.length()
                    && (Character.isDigit(source.charAt(index)) || source.charAt(index) == '.')) {
                index++;
            }
            try {
                return new BigDecimal(source.substring(start, index));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("invalid number in metric formula: "
                        + source.substring(start, index));
            }
        }

        private String identifier() {
            skipWhitespace();
            int start = index;
            while (index < source.length()) {
                char c = source.charAt(index);
                if (Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-') {
                    index++;
                } else {
                    break;
                }
            }
            if (start == index) {
                throw new IllegalArgumentException("expected identifier at position " + index);
            }
            return source.substring(start, index);
        }

        private void expect(char expected) {
            skipWhitespace();
            if (index >= source.length() || source.charAt(index) != expected) {
                throw new IllegalArgumentException("expected '" + expected + "' at position " + index);
            }
            index++;
        }

        private void expectEnd() {
            skipWhitespace();
            if (index != source.length()) {
                throw new IllegalArgumentException("unexpected token at position " + index);
            }
        }

        private boolean consume(char expected) {
            skipWhitespace();
            if (index < source.length() && source.charAt(index) == expected) {
                index++;
                return true;
            }
            return false;
        }

        private char peek() {
            return index < source.length() ? source.charAt(index) : '\0';
        }

        private void skipWhitespace() {
            while (index < source.length() && Character.isWhitespace(source.charAt(index))) {
                index++;
            }
        }

        /** Divide directly at the selected precision; rounding a six-place ratio again can change cents. */
        private int ratioScale() {
            skipWhitespace();
            BigDecimal scale = number();
            if (scale.scale() != 0 || scale.compareTo(BigDecimal.valueOf(RATIO_SCALE)) > 0) {
                throw new IllegalArgumentException("invalid ratio scale");
            }
            return scale.intValueExact();
        }

        private static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator, int scale) {
            if (numerator == null || denominator == null
                    || denominator.compareTo(BigDecimal.ZERO) == 0) {
                return null;
            }
            return numerator.divide(denominator, scale, RoundingMode.HALF_UP);
        }

        private static BigDecimal round(BigDecimal value, BigDecimal scale) {
            if (value == null) {
                return null;
            }
            if (scale == null) {
                throw new IllegalArgumentException("round scale is required");
            }
            try {
                return value.setScale(scale.intValueExact(), RoundingMode.HALF_UP);
            } catch (ArithmeticException e) {
                throw new IllegalArgumentException("round scale must be an integer", e);
            }
        }

        private static BigDecimal add(BigDecimal left, BigDecimal right) {
            return left == null || right == null ? null : left.add(right, MATH_CONTEXT);
        }

        private static BigDecimal subtract(BigDecimal left, BigDecimal right) {
            return left == null || right == null ? null : left.subtract(right, MATH_CONTEXT);
        }

        private static BigDecimal multiply(BigDecimal left, BigDecimal right) {
            return left == null || right == null ? null : left.multiply(right, MATH_CONTEXT);
        }

        private static BigDecimal divide(BigDecimal left, BigDecimal right) {
            if (left == null || right == null || right.compareTo(BigDecimal.ZERO) == 0) {
                return null;
            }
            return left.divide(right, RATIO_SCALE, RoundingMode.HALF_UP);
        }
    }
}

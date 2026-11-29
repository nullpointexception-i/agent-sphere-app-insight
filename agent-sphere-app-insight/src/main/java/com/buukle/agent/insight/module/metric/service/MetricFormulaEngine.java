package com.buukle.agent.insight.module.metric.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Small, closed expression evaluator for pack metric formulas.
 *
 * <p>Supported grammar: numbers, {@code sum(field)}, {@code metric(CODE)},
 * {@code ratio(a, b)}, parentheses, unary minus, and {@code + - * /}. It is deliberately not a
 * general SQL/script engine: unknown functions, identifiers or operators fail fast.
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

        BigDecimal metric(String code);

        default BigDecimal sumWhere(String field, String flagField, BigDecimal threshold) {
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
            String name = identifier();
            expect('(');
            BigDecimal value = switch (name) {
                case "sum" -> sumArgument();
                case "sumWhere" -> {
                    String field = identifier();
                    expect(',');
                    String flagField = identifier();
                    expect(',');
                    BigDecimal threshold = expression();
                    yield provider.sumWhere(field, flagField, threshold);
                }
                case "metric" -> provider.metric(identifier());
                case "ratio" -> {
                    BigDecimal numerator = expression();
                    expect(',');
                    BigDecimal denominator = expression();
                    yield ratio(numerator, denominator);
                }
                default -> throw new IllegalArgumentException(
                        "unsupported metric function: " + name);
            };
            expect(')');
            return value;
        }

        private BigDecimal sumArgument() {
            return provider.sum(identifier());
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
                if (Character.isLetterOrDigit(c) || c == '_' || c == '.') {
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

        private static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
            if (numerator == null || denominator == null
                    || denominator.compareTo(BigDecimal.ZERO) == 0) {
                return null;
            }
            return numerator.divide(denominator, RATIO_SCALE, RoundingMode.HALF_UP);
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

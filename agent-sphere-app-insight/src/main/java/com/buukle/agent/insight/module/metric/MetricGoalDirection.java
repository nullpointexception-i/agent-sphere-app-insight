package com.buukle.agent.insight.module.metric;

/** Direction of a formal metric goal, persisted as a frozen string value. */
public final class MetricGoalDirection {

    /** Ceiling: the metric must not exceed the target; lower is better. */
    public static final String UPPER = "UPPER";
    /** Floor: the metric must reach or exceed the target; higher is better. */
    public static final String LOWER = "LOWER";

    private MetricGoalDirection() {
    }

    /** Normalizes a raw direction token, returning null when blank or unknown. */
    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (trimmed) {
            case UPPER, "CEILING", "上限" -> UPPER;
            case LOWER, "FLOOR", "下限" -> LOWER;
            default -> null;
        };
    }

    public static boolean isValid(String value) {
        return UPPER.equals(value) || LOWER.equals(value);
    }
}

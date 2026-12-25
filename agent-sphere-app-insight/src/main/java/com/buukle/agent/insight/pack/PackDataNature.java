package com.buukle.agent.insight.pack;

/**
 * Data nature of a ledger sheet binding. Simulated supplements and model verification
 * outputs are landed for report evidence but must never be presented as business facts.
 */
public enum PackDataNature {
    /** Ordinary business ledger rows. */
    BUSINESS,
    /** Registered goals, measures, minutes and follow-up records. */
    REGISTRATION,
    /** Workbook sheets explicitly marked as simulated supplement. */
    SIMULATED_SUPPLEMENT,
    /** Forecast model recomputation, backtest and deviation verification outputs. */
    MODEL_VERIFICATION
}

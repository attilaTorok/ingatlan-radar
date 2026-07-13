package dev.attilatorok.radar.savings.dto;

/**
 * Parameters for a savings projection at a future target date.
 *
 * @param targetYearMonth      Target month in {@code "YYYY-MM"} format, e.g. {@code "2027-07"}.
 * @param includeBondInterest  When {@code true}, accumulated bond interest up to the target date
 *                             is added to the projected total.  Bond <em>face values</em> are
 *                             never added (they are already part of the baseline
 *                             {@code currentSavings}).
 * @param ignoreFees           When {@code true}, early-redemption fees are not deducted.
 *                             Use this if you plan to exit bonds at a fee-free window.
 */
public record SavingsProjectionRequest(
        String targetYearMonth,
        boolean includeBondInterest,
        boolean ignoreFees
) {}


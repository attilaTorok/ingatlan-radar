package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;

/**
 * Metadata about a loan type, returned by {@code GET /api/loan/types}.
 * Used by the UI to build the loan-selection panel.
 *
 * @param code                      Enum constant name, e.g. {@code "WEKERLE_PLUSZ"}.
 * @param displayName               Hungarian display name.
 * @param fixedInterestRatePercent  Legally fixed annual rate; {@code null} = user must supply.
 * @param maxAmount                 Statutory maximum loan amount (HUF); {@code null} = no cap.
 * @param maxTermYears              Maximum allowed term in years.
 * @param requiresUserRate          {@code true} when the interest rate must be supplied by the user.
 * @param hasChildEvents            {@code true} when child births trigger forgiveness / moratorium.
 * @param notes                     Key rules as a short human-readable summary.
 */
public record LoanTypeInfo(
        String code,
        String displayName,
        BigDecimal fixedInterestRatePercent,
        BigDecimal maxAmount,
        int maxTermYears,
        boolean requiresUserRate,
        boolean hasChildEvents,
        String notes
) {}


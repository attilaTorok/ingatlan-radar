package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;

/**
 * Prefill payload for the loan screens, taken from the singleton savings profile.
 */
public record LoanDefaults(
        BigDecimal userCurrentSavings,
        BigDecimal partnerFixedContribution,
        BigDecimal fundamentaAmount,
        BigDecimal availableCashEquity,
        BigDecimal userMonthlySavingsContribution,
        double annualSavingsYieldPercent,
        int applicantAge,
        int partnerAge,
        boolean married,
        int existingChildren,
        int plannedChildren,
        boolean firstHome,
        BigDecimal netHouseholdIncome,
        BigDecimal existingMonthlyDebt
) {}

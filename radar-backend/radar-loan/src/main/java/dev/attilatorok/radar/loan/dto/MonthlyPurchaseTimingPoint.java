package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;

/** One candidate purchase month in the 0–N wait comparison. */
public record MonthlyPurchaseTimingPoint(
        int waitMonths,
        String dateLabel,
        BigDecimal projectedPropertyPrice,
        BigDecimal projectedTotalEquity,
        BigDecimal requiredLoanAmount,
        BigDecimal monthlyMortgagePayment,
        BigDecimal rentPlusUtilities,
        BigDecimal terminalNetWorthAtHorizon,
        BigDecimal netWorthAdvantageOverRenting,
        boolean subsidyEligible,
        String cliffWarningMessage
) {}

package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * One feasible financing mix produced by the optimizer.
 */
public record RecommendedStrategy(
        String strategyName,
        String badgeText,
        boolean recommended,
        boolean requiresMarriage,
        List<LoanComponentResult> components,
        BigDecimal totalMonthlyPaymentYear1,
        BigDecimal totalMonthlyPaymentPostYear1,
        BigDecimal requiredCashDownPayment,
        BigDecimal transferTaxSaved,
        BigDecimal expectedPrincipalForgiveness,
        BigDecimal totalRepayment,
        BigDecimal totalInterestPaid,
        double jtmRatioPercent,
        boolean jtmCompliant,
        BigDecimal maxAffordablePropertyPrice,
        List<String> eligibilityNotes,
        List<String> warnings
) {}

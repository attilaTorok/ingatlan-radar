package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Full computed result for a loan scenario.
 *
 * <p>Contains the per-component results plus portfolio-level aggregates and the
 * JTM / DSTI affordability check.</p>
 *
 * @param scenarioId                Persisted scenario ID ({@code null} for transient calculations).
 * @param name                      Scenario label.
 * @param propertyPrice             Property purchase price (HUF).
 * @param ownContribution           Buyer's cash contribution (HUF).
 * @param netMonthlyIncome          Net monthly income (HUF).
 * @param components                Per-component results, one per selected loan.
 * @param totalLoanAmount           Sum of all {@code approvedAmount}s (HUF).
 * @param totalMonthlyPayment       Sum of all {@code monthlyPaymentFromYear2} values –
 *                                  the "steady state" monthly burden from Year 2 onwards.
 * @param totalMonthlyPaymentYear1  Sum of all {@code monthlyPaymentYear1} values –
 *                                  the first-year monthly burden
 *                                  (lower for CSOK Plusz due to interest-only period).
 * @param totalEffectiveRepayment   Sum of all {@code effectiveTotalRepayment} values
 *                                  after forgiveness events.
 * @param totalForgiven             Sum of all principal forgiven across components (HUF).
 * @param fundingGap                {@code propertyPrice − ownContribution − totalLoanAmount}.
 *                                  Positive = still needs funding; negative = over-funded
 *                                  (e.g. Babaváró covers more than the gap).
 * @param jtmLimit                  Maximum allowed total monthly payment per JTM/DSTI rules.
 * @param jtmExceeded               {@code true} when steady-state monthly payment exceeds the limit.
 * @param jtmNote                   Human-readable JTM rule explanation.
 * @param renovationCosts           15 % of property price reserved for renovation (HUF);
 *                                  {@code null} when {@code includeRenovationCosts} was {@code false}.
 * @param transferTax               4 % property transfer tax (vagyonátruházási illeték, HUF);
 *                                  {@code null} when {@code includeRenovationCosts} was {@code false}.
 * @param totalAcquisitionCost      {@code propertyPrice + renovationCosts + transferTax}
 *                                  – the all-in cash needed to close the deal;
 *                                  equals {@code propertyPrice} when flag is off.
 */
public record LoanScenarioResult(
        Long scenarioId,
        String name,
        BigDecimal propertyPrice,
        BigDecimal ownContribution,
        BigDecimal netMonthlyIncome,
        List<LoanComponentResult> components,
        BigDecimal totalLoanAmount,
        BigDecimal totalMonthlyPayment,
        BigDecimal totalMonthlyPaymentYear1,
        BigDecimal totalEffectiveRepayment,
        BigDecimal totalForgiven,
        BigDecimal fundingGap,
        BigDecimal jtmLimit,
        boolean jtmExceeded,
        String jtmNote,
        BigDecimal renovationCosts,
        BigDecimal transferTax,
        BigDecimal totalAcquisitionCost
) {}


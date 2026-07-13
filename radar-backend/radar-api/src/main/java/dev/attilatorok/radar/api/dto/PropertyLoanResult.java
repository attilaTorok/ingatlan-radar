package dev.attilatorok.radar.api.dto;

import dev.attilatorok.radar.savings.dto.SavingsProjectionResult;

import java.math.BigDecimal;
import java.util.List;

/**
 * Full result of a property-purchase affordability calculation.
 *
 * <h2>Reading order</h2>
 * <ol>
 *   <li>{@link #savings} – how much you will have at the target date.</li>
 *   <li>{@link #ownContribution} – equals {@code savings.totalAvailable}.</li>
 *   <li>{@link #loans} – which loans were applied and their individual numbers.</li>
 *   <li>{@link #fundingGap} – should be 0 when all loans together close the gap.</li>
 *   <li>Monthly / total repayment, adjusted for child forgiveness and employer bonus.</li>
 * </ol>
 *
 * @param savings                       Savings projection at the target date.
 * @param propertyPrice                 Property purchase price (HUF).
 * @param ownContribution               Liquid savings available = {@code savings.totalAvailable}.
 * @param loans                         Applied loans in priority order.
 * @param fundingGap                    {@code propertyPrice − ownContribution − totalLoanAmount}.
 *                                      Positive = still uncovered; 0 = fully funded.
 * @param totalLoanAmount               Sum of all applied loan amounts.
 * @param totalMonthlyPayment           Combined monthly payment from Year 2.
 * @param totalMonthlyPaymentYear1      Combined monthly payment in Year 1.
 * @param totalRepayment                Total repayment before forgiveness and employer bonus.
 * @param totalForgiven                 Principal forgiven via child-birth events.
 * @param effectiveTotalRepayment       After child forgiveness, before employer bonus.
 * @param employerBonusEnabled          Whether the employer bonus was applied.
 * @param employerBonusMonthlyReduction Monthly payment reduction from employer bonus (83 333 HUF).
 * @param employerBonusTotalReduction   Total reduction ({@code maxTermYears × 1 000 000 HUF}).
 * @param adjustedMonthlyPayment        After employer bonus.
 * @param adjustedTotalRepayment        After both child forgiveness and employer bonus.
 * @param transferTaxAmount              Property transfer duty (vagyonszerzési illeték).
 *                                      0 when CSOK Plusz is selected (full waiver);
 *                                      4 % of {@code propertyPrice} otherwise.
 * @param jtmLimit                      Maximum allowed monthly payment per JTM/DSTI rule.
 * @param jtmExceeded                   {@code true} when monthly payment exceeds JTM limit.
 * @param jtmNote                       Plain-text JTM rule explanation.
 */
public record PropertyLoanResult(
        SavingsProjectionResult savings,
        BigDecimal propertyPrice,
        BigDecimal ownContribution,
        List<LoanBreakdownItem> loans,
        BigDecimal transferTaxAmount,
        BigDecimal fundingGap,
        BigDecimal totalLoanAmount,
        BigDecimal totalMonthlyPayment,
        BigDecimal totalMonthlyPaymentYear1,
        BigDecimal totalRepayment,
        BigDecimal totalForgiven,
        BigDecimal effectiveTotalRepayment,
        boolean employerBonusEnabled,
        BigDecimal employerBonusMonthlyReduction,
        BigDecimal employerBonusTotalReduction,
        BigDecimal adjustedMonthlyPayment,
        BigDecimal adjustedTotalRepayment,
        BigDecimal jtmLimit,
        boolean jtmExceeded,
        String jtmNote
) {}


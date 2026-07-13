package dev.attilatorok.radar.api.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Request for the combined "how much can I afford?" calculation.
 *
 * <h2>Calculation flow</h2>
 * <ol>
 *   <li>Project savings at {@code targetYearMonth} using the stored {@code SavingsProfile}.</li>
 *   <li>Use projected total as own contribution ({@code önerő}).</li>
 *   <li>Apply selected loans in priority order:
 *       Babaváró → CSOK Plusz → OtthonStart → Piaci.
 *       Each loan covers as much of the remaining property-price gap as possible
 *       (capped to its statutory maximum).</li>
 *   <li>Optionally deduct the employer housing bonus from the total repayment.</li>
 * </ol>
 *
 * @param targetYearMonth     Savings projection target, e.g. {@code "2027-07"}.
 * @param propertyPrice       Purchase price of the property (HUF).
 * @param includeBondInterest Add accrued bond interest to the projected savings.
 * @param ignoreBondFees      Do not deduct early-redemption fees (assume fee-free exit).
 * @param applyEmployerBonus  Employer gives 1 000 000 HUF/year for the loan.
 *                            Reduces monthly payment by 83 333 HUF and total by
 *                            {@code maxTermYears × 1 000 000 HUF}.
 * @param netMonthlyIncome    Net household income (HUF) for JTM / DSTI check.
 * @param loans               Loan types to consider, in any order (will be sorted by priority).
 */
public record PropertyLoanRequest(
        String targetYearMonth,
        BigDecimal propertyPrice,
        boolean includeBondInterest,
        boolean ignoreBondFees,
        boolean applyEmployerBonus,
        BigDecimal netMonthlyIncome,
        List<LoanTypeConfig> loans
) {}


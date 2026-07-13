package dev.attilatorok.radar.savings.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Projected total savings available at a future target date.
 *
 * @param targetDate             First day of the target month.
 * @param monthsAccumulated      Number of complete future months counted in {@link #monthlySavingsTotal}
 *                               (current month is excluded per user convention).
 * @param currentSavings         Baseline – what you have right now (includes bond face values).
 * @param monthlySavingsTotal    {@code monthlyContribution × monthsAccumulated}.
 * @param partnerContribution    One-time partner lump-sum.
 * @param fundamentaAmount       One-time Fundamenta payout.
 * @param bondInterestEarned     Interest accrued on all bonds up to {@link #targetDate};
 *                               {@code 0} when {@code includeBondInterest} was {@code false}.
 * @param bondFeesDeducted       Early-redemption fees that would apply on {@link #targetDate};
 *                               {@code 0} when {@code ignoreFees} was {@code true}.
 * @param totalAvailable         Sum of all components: the projected liquid savings.
 */
public record SavingsProjectionResult(
        LocalDate targetDate,
        int monthsAccumulated,
        BigDecimal currentSavings,
        BigDecimal monthlySavingsTotal,
        BigDecimal partnerContribution,
        BigDecimal fundamentaAmount,
        BigDecimal bondInterestEarned,
        BigDecimal bondFeesDeducted,
        BigDecimal totalAvailable
) {}


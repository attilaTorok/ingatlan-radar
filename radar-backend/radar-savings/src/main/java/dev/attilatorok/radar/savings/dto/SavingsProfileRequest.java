package dev.attilatorok.radar.savings.dto;

import java.math.BigDecimal;

/**
 * Request to update the savings profile (the user's financial baseline).
 *
 * @param currentSavings       Total liquid savings today, <em>including</em> bond face values (HUF).
 * @param monthlyContribution  Amount saved from salary each month (HUF).
 * @param partnerContribution  Partner's one-time lump-sum contribution (HUF).
 * @param fundamentaAmount     Fundamenta savings contract payout (HUF).
 */
public record SavingsProfileRequest(
        BigDecimal currentSavings,
        BigDecimal monthlyContribution,
        BigDecimal partnerContribution,
        BigDecimal fundamentaAmount
) {}


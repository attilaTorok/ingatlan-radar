package dev.attilatorok.radar.savings.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/**
 * Request to update the singleton savings profile.
 *
 * @param currentSavings       Total liquid savings today, including bond face values (HUF).
 * @param monthlyContribution  Amount saved from salary each month (HUF).
 * @param partnerContribution  Partner's one-time lump-sum contribution (HUF).
 * @param fundamentaAmount     Fundamenta savings contract payout (HUF).
 * @param applicantAge         Applicant age. Null keeps the default (30).
 * @param partnerAge           Partner age. Null keeps the default (26).
 * @param isMarried            Current marital status. Does not imply marriage at purchase.
 * @param existingChildren     Children already in the household.
 * @param plannedChildren      Children planned before or at the purchase (0–3).
 * @param isFirstHome          Whether the purchase is the first home.
 * @param netHouseholdIncome   Combined net monthly income (HUF).
 * @param existingMonthlyDebt  Existing monthly debt service (HUF).
 */
public record SavingsProfileRequest(
        BigDecimal currentSavings,
        BigDecimal monthlyContribution,
        BigDecimal partnerContribution,
        BigDecimal fundamentaAmount,
        Integer applicantAge,
        Integer partnerAge,
        @JsonProperty("isMarried") Boolean isMarried,
        Integer existingChildren,
        Integer plannedChildren,
        @JsonProperty("isFirstHome") Boolean isFirstHome,
        BigDecimal netHouseholdIncome,
        BigDecimal existingMonthlyDebt
) {}

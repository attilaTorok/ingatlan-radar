package dev.attilatorok.radar.loan.dto;

import dev.attilatorok.radar.loan.entity.LoanType;

import java.math.BigDecimal;

/**
 * Input parameters for one loan product within a scenario.
 *
 * <p>Fields that are {@code null} fall back to the type's statutory defaults
 * (e.g. maximum amount, maximum term, fixed interest rate).</p>
 *
 * @param loanType                    The loan product to model.
 * @param requestedAmount             Desired loan amount (HUF); {@code null} = use statutory max.
 * @param termYears                   Desired term; {@code null} = use statutory max.
 * @param interestRatePercent         Annual rate (%); required for {@code PIACI},
 *                                    ignored for other types (their rate is fixed by law).
 * @param childrenExisting            Children born before loan application (CSOK Plusz cap).
 * @param childrenUndertaken          Children committed to having (CSOK Plusz cap + Babaváró).
 * @param childrenBorn                Children born since application (drives forgiveness events).
 * @param penaltyReferenceRatePercent Babaváró penalty reference rate (%);
 *                                    {@code null} defaults to 12 %.
 *                                    Set non-null to model the "no child in 5 years" penalty.
 */
public record LoanComponentRequest(
        LoanType loanType,
        BigDecimal requestedAmount,
        Integer termYears,
        BigDecimal interestRatePercent,
        Integer childrenExisting,
        Integer childrenUndertaken,
        Integer childrenBorn,
        BigDecimal penaltyReferenceRatePercent
) {}


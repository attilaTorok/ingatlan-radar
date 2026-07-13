package dev.attilatorok.radar.api.dto;

import dev.attilatorok.radar.loan.entity.LoanType;

import java.math.BigDecimal;

/**
 * Configuration for one loan type in a property purchase calculation.
 *
 * @param loanType              Which loan product to include.
 * @param termYears             Loan term; {@code null} = use statutory maximum.
 * @param interestRatePercent   Annual rate (%) – required for {@code PIACI}; ignored for fixed-rate types.
 * @param childrenExisting      Children already born before application (CSOK Plusz cap).
 * @param childrenUndertaken    Children committed to having (CSOK Plusz cap + Babaváró).
 * @param childrenBorn          Children born since application (triggers forgiveness events).
 */
public record LoanTypeConfig(
        LoanType loanType,
        Integer termYears,
        BigDecimal interestRatePercent,
        Integer childrenExisting,
        Integer childrenUndertaken,
        Integer childrenBorn
) {}


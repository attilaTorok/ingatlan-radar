package dev.attilatorok.radar.api.dto;

import dev.attilatorok.radar.loan.dto.LoanEvent;
import dev.attilatorok.radar.loan.entity.LoanType;

import java.math.BigDecimal;
import java.util.List;

/**
 * One applied loan product within a property purchase calculation.
 *
 * @param loanType                  The loan type.
 * @param loanTypeName              Hungarian display name.
 * @param appliedAmount             Loan amount actually applied (HUF), capped to the remaining gap and statutory max.
 * @param interestRatePercent       Effective annual rate (%).
 * @param termYears                 Loan term in years.
 * @param monthlyPayment            Monthly payment from Year 2 onward (Year 1 = interest-only for CSOK Plusz).
 * @param monthlyPaymentYear1       Monthly payment in Year 1.
 * @param totalRepayment            Total cost without child forgiveness or employer bonus.
 * @param totalForgiven             Principal forgiven via child-birth events.
 * @param effectiveTotalRepayment   {@code totalRepayment − totalForgiven}.
 * @param events                    Triggered child-birth events (description + amounts).
 */
public record LoanBreakdownItem(
        LoanType loanType,
        String loanTypeName,
        BigDecimal appliedAmount,
        BigDecimal interestRatePercent,
        int termYears,
        BigDecimal monthlyPayment,
        BigDecimal monthlyPaymentYear1,
        BigDecimal totalRepayment,
        BigDecimal totalForgiven,
        BigDecimal effectiveTotalRepayment,
        List<LoanEvent> events
) {}


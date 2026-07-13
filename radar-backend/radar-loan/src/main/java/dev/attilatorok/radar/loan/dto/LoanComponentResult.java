package dev.attilatorok.radar.loan.dto;

import dev.attilatorok.radar.loan.entity.LoanType;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;

/**
 * Computed result for a single loan component.
 *
 * <p>All monetary values are in HUF, rounded to whole forints.</p>
 */
@Getter
@Builder
public class LoanComponentResult {

    // ── Identity ──────────────────────────────────────────────────────────────
    private final LoanType loanType;
    private final String   loanTypeName;

    // ── Effective parameters (after capping to statutory limits) ──────────────
    private final BigDecimal approvedAmount;
    private final BigDecimal interestRatePercent;
    private final int        termYears;
    private final int        termMonths;

    /**
     * Statutory maximum amount for this loan type.
     * For CSOK Plusz this is already the child-count-adjusted cap.
     */
    private final BigDecimal typeMaxAmount;

    /**
     * {@code true} when the user's requested amount exceeds the statutory maximum
     * (the calculation uses the capped {@link #approvedAmount} instead).
     */
    private final boolean amountCapped;

    // ── Base calculation (ignoring child-birth events) ────────────────────────

    /**
     * Standard monthly payment assuming no events occur.
     * For CSOK Plusz this is the payment from Month 13 onwards (Year 1 is interest-only).
     */
    private final BigDecimal monthlyPaymentBase;

    /** Total repaid over the full term, no events. */
    private final BigDecimal totalRepaymentBase;

    // ── CSOK Plusz – year 1 is interest-only ─────────────────────────────────

    /** Month 1–12 interest-only payment (equals {@link #monthlyPaymentBase} for non-CSOK loans). */
    private final BigDecimal monthlyPaymentYear1;

    /**
     * Month 13+ annuity payment.
     * Same as {@link #monthlyPaymentBase} for all loan types except CSOK Plusz.
     */
    private final BigDecimal monthlyPaymentFromYear2;

    // ── Event calculation (child-birth triggers) ──────────────────────────────

    /** Events that have been triggered (or modelled) for this component. */
    private final List<LoanEvent> events;

    /** Sum of all principal forgiven by triggered events (HUF). */
    private final BigDecimal totalForgiven;

    /** Total months during which payments are paused due to triggered events. */
    private final int totalPausedMonths;

    /**
     * Principal remaining after all forgiveness events.
     * {@code approvedAmount - totalForgiven}, minimum 0.
     */
    private final BigDecimal effectivePrincipal;

    /**
     * Estimated total repayment after all forgiveness events and at the current rate.
     * Does not account for paused months extending the actual calendar time.
     */
    private final BigDecimal effectiveTotalRepayment;

    // ── Human-readable notes ──────────────────────────────────────────────────

    /** Key rules and constraints for this loan type in plain text. */
    private final String typeNotes;
}


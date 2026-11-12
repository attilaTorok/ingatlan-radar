package dev.attilatorok.radar.loan.entity;

import java.math.BigDecimal;

/**
 * The four Hungarian government-supported / market loan products supported by this module.
 *
 * <p>Each type carries its fixed legal parameters (2026 rules).  The calculator classes
 * use these constants as authoritative caps; user-supplied values are clamped to them.</p>
 */
public enum LoanType {

    /**
     * Babaváró Hitel – state-subsidised unsecured baby-expectancy loan.
     * 0 % interest, max 11 M HUF, max 20 years.
     * Interest stays 0 % as long as a child is born within 5 years; forgiveness
     * events reduce or eliminate the principal upon each subsequent birth.
     */
    BABAVARO(
            "Babaváró Hitel",
            BigDecimal.ZERO,
            new BigDecimal("11000000"),
            20),

    /**
     * CSOK Plusz – family housing support mortgage.
     * Fixed 3 % interest, 10–25 year term.
     * Maximum loan amount depends on total children (existing + committed):
     * 1 child → 15 M, 2 children → 30 M, 3+ children → 50 M.
     * Year 1 is interest-only; principal repayment starts in month 13.
     */
    CSOK_PLUSZ(
            "CSOK Plusz",
            new BigDecimal("3"),
            new BigDecimal("50000000"),   // absolute ceiling; effective cap is child-count based
            25),

    /**
     * Wekerle+ (formerly OtthonStart) – first-time buyer mortgage.
     * Interest is 5 % for existing properties and 3 % for new builds.
     * Listings do not store a construction year, so the default rate is 5 %
     * unless the caller sets {@code newlyBuilt}.
     * Max 50 M HUF, max 25 years. Standard annuity; no child-based events.
     */
    OTTHON_START(
            "Wekerle+",
            new BigDecimal("5"),
            new BigDecimal("50000000"),
            25),

    /**
     * Piaci Hitel – standard market mortgage.
     * Interest rate is set by the user (2026 estimates: 6.5–7.5 %).
     * Standard annuity; no child-based events.
     */
    PIACI(
            "Piaci Hitel",
            null,   // null = rate must be provided by the user
            null,   // null = no statutory cap; determined by LTV / bank policy
            30);

    // ── Metadata ──────────────────────────────────────────────────────────────

    /** UI-friendly Hungarian name. */
    public final String displayName;

    /**
     * Legally fixed annual interest rate (%).
     * {@code null} for {@link #PIACI} – the user must supply the rate.
     */
    public final BigDecimal fixedInterestRatePercent;

    /**
     * Absolute statutory maximum loan amount (HUF).
     * {@code null} means no statutory cap (bank / LTV determines it).
     */
    public final BigDecimal maxAmount;

    /** Maximum allowed loan term in years. */
    public final int maxTermYears;

    LoanType(String displayName,
             BigDecimal fixedInterestRatePercent,
             BigDecimal maxAmount,
             int maxTermYears) {
        this.displayName = displayName;
        this.fixedInterestRatePercent = fixedInterestRatePercent;
        this.maxAmount = maxAmount;
        this.maxTermYears = maxTermYears;
    }

    /** Returns {@code true} if this loan type requires a user-supplied interest rate. */
    public boolean requiresUserRate() {
        return fixedInterestRatePercent == null;
    }
}


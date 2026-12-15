package dev.attilatorok.radar.loan.entity;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.math.BigDecimal;

/**
 * Hungarian government-supported and market loan products (2026 rules).
 *
 * <p>Each type carries its fixed legal parameters. Calculator classes use these
 * constants as authoritative caps; user-supplied values are clamped to them.</p>
 */
public enum LoanType {

    /**
     * Babaváró – state-subsidised unsecured loan.
     * 0% interest plus a 0.5% annual state guarantee fee, max 11 M HUF, 5–20 years.
     */
    BABAVARO(
            "Babaváró Hitel",
            BigDecimal.ZERO,
            new BigDecimal("11000000"),
            20),

    /**
     * CSOK Plusz – family housing mortgage.
     * Fixed 3%, 10–25 years. Child-count cap is applied by the calculator.
     * Year 1 is interest-only.
     */
    CSOK_PLUSZ(
            "CSOK Plusz",
            new BigDecimal("3"),
            new BigDecimal("50000000"),
            25),

    /**
     * Wekerle Plusz (replaces Otthon Start).
     * 3% for new builds, 5% for resale. Max 50 M HUF, max 25 years.
     * The enum default rate is the resale rate; callers pass 3% for new builds.
     */
    WEKERLE_PLUSZ(
            "Wekerle Plusz",
            new BigDecimal("5"),
            new BigDecimal("50000000"),
            25),

    /**
     * Falusi CSOK non-repayable grant. Amount depends on child count.
     * Not a loan: monthly payment is zero and the grant is never repaid.
     */
    FALUSI_CSOK(
            "Falusi CSOK",
            BigDecimal.ZERO,
            new BigDecimal("15000000"),
            0),

    /**
     * Optional 3% Falusi CSOK loan. Caps: 10 M (2 children), 15 M (3+).
     */
    FALUSI_CSOK_HITEL(
            "Falusi CSOK hitel",
            new BigDecimal("3"),
            new BigDecimal("15000000"),
            25),

    /**
     * Market mortgage. Rate is supplied by the caller (2026 estimates 6.5–7.2%).
     */
    PIACI(
            "Piaci Hitel",
            null,
            null,
            30);

    /** UI-friendly Hungarian name. */
    public final String displayName;

    /**
     * Legally fixed annual interest rate (%).
     * {@code null} for {@link #PIACI} – the caller must supply the rate.
     */
    public final BigDecimal fixedInterestRatePercent;

    /**
     * Absolute statutory maximum amount (HUF).
     * {@code null} means no statutory cap.
     */
    public final BigDecimal maxAmount;

    /** Maximum allowed term in years. Zero for the non-repayable grant. */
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

    /** Returns {@code true} if this product requires a caller-supplied interest rate. */
    public boolean requiresUserRate() {
        return fixedInterestRatePercent == null;
    }

    /**
     * Accepts the current name and the legacy {@code OTTHON_START} code so saved
     * presets keep deserialising after the Wekerle Plusz rename.
     */
    @JsonCreator
    public static LoanType fromJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        if ("OTTHON_START".equalsIgnoreCase(raw.trim())) return WEKERLE_PLUSZ;
        return LoanType.valueOf(raw.trim());
    }
}

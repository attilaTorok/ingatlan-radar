package dev.attilatorok.radar.savings.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Full portfolio snapshot calculated for a specific {@link #queryDate}.
 *
 * <p>The UI should display the per-bond details from {@link #bonds} and the
 * aggregate totals at the bottom of the page.</p>
 */
public record BondPortfolioResponse(

        /** The date all computed values refer to. */
        LocalDate queryDate,

        /** Individual bond calculations, ordered by maturity date ascending. */
        List<BondCalculationResult> bonds,

        // ── Portfolio-level aggregates ───────────────────────────────────────

        /**
         * Sum of all {@code faceValue}s – total capital deployed.
         */
        BigDecimal totalInvested,

        /**
         * Sum of all {@code interestEarned} values on {@code queryDate}.
         */
        BigDecimal totalInterestEarned,

        /**
         * Sum of all {@code currentValue}s ({@code totalInvested + totalInterestEarned}).
         */
        BigDecimal totalCurrentValue,

        /**
         * Sum of all early-redemption fees that would apply if every bond were
         * redeemed on {@code queryDate}.
         */
        BigDecimal totalEarlyRedemptionFees,

        /**
         * Net portfolio value after deducting all early-redemption fees
         * ({@code totalCurrentValue - totalEarlyRedemptionFees}).
         */
        BigDecimal totalNetValueIfRedeemed
) {}


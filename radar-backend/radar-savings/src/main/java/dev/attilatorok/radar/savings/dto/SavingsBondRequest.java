package dev.attilatorok.radar.savings.dto;

import dev.attilatorok.radar.savings.entity.BondType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Incoming payload for creating a bond holding.
 *
 * <p>Flat-rate bonds: set {@code interestRatePercent}.<br>
 * Stepped-rate bonds (e.g. MAP_Plus): set {@code startingInterestRatePercent},
 * {@code endingInterestRatePercent} and {@code interestStepMonths}.</p>
 *
 * <p>Early redemption without fee: set {@code freeRedemptionPeriodMonths} +
 * {@code freeRedemptionWindowDays} to define the recurring free window.</p>
 */
public record SavingsBondRequest(

        /** Human-readable label, e.g. "MÁP Plusz – 3. sorozat". */
        String name,

        /** Bond type / series identifier. */
        BondType bondType,

        /** Actual purchase date (used for bookkeeping). */
        LocalDate purchaseDate,

        /**
         * Date from which interest accrual begins.
         * May be before {@code purchaseDate} when buying on the secondary market
         * or buying into an already-running series.
         */
        LocalDate bondStartingDate,

        /** Date the bond matures (final payout). */
        LocalDate maturityDate,

        /**
         * Bond duration in months.
         * E.g. 60 for a 5-year MAP_Plus.  When provided together with
         * {@code interestStepMonths}, the number of steps is derived automatically.
         */
        Integer durationMonths,

        /** Principal / face value in HUF. */
        BigDecimal faceValue,

        // ── Interest ────────────────────────────────────────────────────────

        /** Annual interest rate (%) for flat-rate bonds. */
        BigDecimal interestRatePercent,

        /** Annual interest rate (%) for the first step period. */
        BigDecimal startingInterestRatePercent,

        /** Annual interest rate (%) for the last step period. */
        BigDecimal endingInterestRatePercent,

        /**
         * Length of each interest step in months.
         * 12 → rate changes every year (MAP_Plus).
         * 1 → rate changes every month (DKJ).
         */
        Integer interestStepMonths,

        // ── Early redemption ────────────────────────────────────────────────

        /**
         * Early-redemption penalty as a % of face value.
         * {@code null} = no fee.
         */
        BigDecimal earlyRedemptionFeePercent,

        /**
         * Recurring free-redemption window period in months.
         * E.g. {@code 12} → free window opens every year on the bond start anniversary.
         * {@code null} = no free window.
         */
        Integer freeRedemptionPeriodMonths,

        /**
         * How many days after the anniversary the free window stays open.
         * E.g. {@code 5} → window runs from anniversary day to anniversary + 5 days.
         */
        Integer freeRedemptionWindowDays,

        // ── Optional ────────────────────────────────────────────────────────

        /**
         * Expected total payout on maturity.  If {@code null} the service will
         * compute it automatically.
         */
        BigDecimal expectedMaturityValue,

        String notes
) {}


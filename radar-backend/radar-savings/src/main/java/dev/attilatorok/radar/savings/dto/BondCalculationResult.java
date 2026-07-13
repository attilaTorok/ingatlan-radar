package dev.attilatorok.radar.savings.dto;

import dev.attilatorok.radar.savings.entity.BondType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Per-bond result enriched with values computed for a specific query date.
 *
 * <p>Fields starting with {@code total} / {@code net} are always calculated
 * relative to {@link #queryDate}.</p>
 */
public record BondCalculationResult(

        // ── Identity ────────────────────────────────────────────────────────
        Long id,
        String name,
        BondType bondType,

        // ── Dates ───────────────────────────────────────────────────────────
        LocalDate purchaseDate,
        LocalDate bondStartingDate,
        LocalDate maturityDate,

        // ── Bond parameters ─────────────────────────────────────────────────
        Integer durationMonths,
        BigDecimal faceValue,

        /** Annual rate for flat-rate bonds; {@code null} for stepped bonds. */
        BigDecimal interestRatePercent,
        BigDecimal startingInterestRatePercent,
        BigDecimal endingInterestRatePercent,
        Integer interestStepMonths,

        BigDecimal earlyRedemptionFeePercent,
        Integer freeRedemptionPeriodMonths,
        Integer freeRedemptionWindowDays,

        BigDecimal expectedMaturityValue,
        String notes,

        // ── Computed for queryDate ───────────────────────────────────────────

        /** The date these computed values refer to. */
        LocalDate queryDate,

        /**
         * Interest accrued from {@code bondStartingDate} up to {@code queryDate}
         * (or {@code maturityDate} if the bond has already matured), in HUF.
         */
        BigDecimal interestEarned,

        /**
         * {@code faceValue + interestEarned} – the gross value on {@code queryDate}.
         */
        BigDecimal currentValue,

        /**
         * {@code true} when {@code queryDate} falls inside a free-redemption window,
         * meaning the bond can be redeemed without penalty on that day.
         */
        boolean inFreeRedemptionWindow,

        /**
         * Early-redemption fee in HUF if the bond is redeemed on {@code queryDate}.
         * {@code 0} if already matured, in a free window, or no fee is defined.
         */
        BigDecimal earlyRedemptionFee,

        /**
         * {@code currentValue - earlyRedemptionFee} – the net proceeds if redeemed
         * on {@code queryDate}.
         */
        BigDecimal netValueIfRedeemed
) {}


package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;

/**
 * One step of a real lease: from this month onward the rent is {@code monthlyRent}
 * until the next step. Utilities are not included.
 *
 * @param fromYearMonth first month this rent applies, {@code yyyy-MM}
 * @param monthlyRent   lease amount that month, without utilities (HUF)
 */
public record RentStep(
        String fromYearMonth,
        BigDecimal monthlyRent
) {}

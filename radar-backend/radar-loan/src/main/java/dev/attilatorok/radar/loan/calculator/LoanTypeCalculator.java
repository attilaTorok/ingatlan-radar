package dev.attilatorok.radar.loan.calculator;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.entity.LoanType;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Contract for a single loan-type calculator.
 *
 * <p>Each implementation encodes the statutory rules for one {@link LoanType} and
 * produces a fully-computed {@link LoanComponentResult} directly from the request DTO.
 * No persistence or entity mapping is involved – the module is purely stateless.</p>
 */
public interface LoanTypeCalculator {

    /** Returns the {@link LoanType} this calculator handles. */
    LoanType getSupportedType();

    /**
     * Calculates all derived values for the given component request.
     *
     * @param comp the user's input parameters for this loan type
     * @return fully computed result DTO
     */
    LoanComponentResult calculate(LoanComponentRequest comp);

    // ── Shared maths helpers (default methods) ────────────────────────────────

    BigDecimal BD100 = BigDecimal.valueOf(100);

    /**
     * Standard annuity (PMT) formula: M = P × r / (1 − (1 + r)^−n)
     * where {@code r} is the monthly rate and {@code n} is total months.
     * Returns {@code principal / n} when the rate is 0.
     */
    default BigDecimal annuity(BigDecimal principal, BigDecimal annualRatePercent, int termMonths) {
        if (termMonths <= 0) return BigDecimal.ZERO;
        double p = principal.doubleValue();
        double r = annualRatePercent.doubleValue() / 100.0 / 12.0;
        if (r == 0.0) {
            return principal.divide(BigDecimal.valueOf(termMonths), 0, RoundingMode.HALF_UP);
        }
        double pmt = p * r / (1.0 - Math.pow(1.0 + r, -termMonths));
        return BigDecimal.valueOf(Math.round(pmt));
    }

    /** Returns {@code value} if non-null, otherwise {@code defaultValue}. */
    default <T> T orElse(T value, T defaultValue) {
        return value != null ? value : defaultValue;
    }

    /** Returns the smaller of {@code value} and {@code cap}. */
    default int cap(int value, int cap) {
        return Math.min(value, cap);
    }

    /** Returns the smaller of {@code value} and {@code cap}. */
    default BigDecimal cap(BigDecimal value, BigDecimal cap) {
        return value.min(cap);
    }
}


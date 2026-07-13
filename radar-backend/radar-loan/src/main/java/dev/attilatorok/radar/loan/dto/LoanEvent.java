package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;

/**
 * A single triggered event on a loan component (child birth forgiveness or moratorium).
 *
 * @param description       Human-readable Hungarian description of the event.
 * @param principalForgiven Amount of principal forgiven by this event (0 if none).
 * @param pauseMonths       Number of monthly payments paused by this event (0 if none).
 */
public record LoanEvent(
        String description,
        BigDecimal principalForgiven,
        int pauseMonths
) {}


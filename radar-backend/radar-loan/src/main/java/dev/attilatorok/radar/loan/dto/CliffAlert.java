package dev.attilatorok.radar.loan.dto;

/** A month where waiting crosses a subsidy price or age limit. */
public record CliffAlert(
        int month,
        String message
) {}

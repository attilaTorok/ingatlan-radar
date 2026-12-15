package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Ranked financing strategies for one property and household.
 */
public record LoanRecommendationResult(
        List<RecommendedStrategy> strategies,
        List<String> warnings,
        BigDecimal maxAffordablePropertyPrice
) {}

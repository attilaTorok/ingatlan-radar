package dev.attilatorok.radar.api.dto;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * API response for a saved loan planning profile.
 */
public record LoanProfileResponse(
        Long id,
        String name,
        BigDecimal propertyPrice,
        BigDecimal ownContribution,
        BigDecimal netMonthlyIncome,
        String notes,
        boolean includeRenovationCosts,
        List<LoanComponentRequest> components,
        LocalDateTime savedAt,
        LocalDateTime updatedAt
) {}


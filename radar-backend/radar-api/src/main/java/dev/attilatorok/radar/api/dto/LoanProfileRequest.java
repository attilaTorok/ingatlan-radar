package dev.attilatorok.radar.api.dto;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;

import java.math.BigDecimal;
import java.util.List;

/**
 * Request body for creating or updating a saved loan profile.
 */
public record LoanProfileRequest(
        String name,
        BigDecimal propertyPrice,
        BigDecimal ownContribution,
        BigDecimal netMonthlyIncome,
        String notes,
        boolean includeRenovationCosts,
        List<LoanComponentRequest> components
) {}


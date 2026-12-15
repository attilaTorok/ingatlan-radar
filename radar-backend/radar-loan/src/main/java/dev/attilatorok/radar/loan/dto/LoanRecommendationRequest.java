package dev.attilatorok.radar.loan.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.attilatorok.radar.loan.model.PropertyType;

import java.math.BigDecimal;

/**
 * Input for the loan-mix optimizer.
 * Null household fields are filled from the savings profile by the API layer;
 * the optimizer also applies defaults so it can run without that layer.
 */
public record LoanRecommendationRequest(
        String propertyId,
        BigDecimal propertyPrice,
        Integer floorAreaSqm,
        PropertyType propertyType,
        @JsonProperty("isNewBuild") Boolean isNewBuild,
        @JsonProperty("isPreferredRuralSettlement") Boolean isPreferredRuralSettlement,
        String energyRating,
        String city,
        BigDecimal availableCashEquity,
        BigDecimal netMonthlyIncome,
        BigDecimal existingMonthlyDebt,
        @JsonProperty("assumeMarriedAtPurchase") Boolean assumeMarriedAtPurchase,
        @JsonProperty("isMarried") Boolean isMarried,
        Integer applicantAge,
        Integer partnerAge,
        Integer existingChildren,
        Integer plannedChildren,
        @JsonProperty("isFirstHome") Boolean isFirstHome,
        BigDecimal existingOtherPropertyValue,
        Integer preferredTermYears,
        BigDecimal marketInterestRate
) {}

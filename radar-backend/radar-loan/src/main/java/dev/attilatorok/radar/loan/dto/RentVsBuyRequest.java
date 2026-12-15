package dev.attilatorok.radar.loan.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.attilatorok.radar.loan.model.PropertyType;

import java.math.BigDecimal;

/**
 * Month-by-month rent-versus-buy input.
 * Null savings and household fields are filled from the profile by the API layer.
 */
public record RentVsBuyRequest(
        String propertyId,
        BigDecimal currentMonthlyRent,
        BigDecimal currentMonthlyRentUtilities,
        Double annualRentInflationPercent,
        BigDecimal userCurrentSavings,
        BigDecimal partnerFixedContribution,
        BigDecimal userMonthlySavingsContribution,
        Double annualSavingsYieldPercent,
        BigDecimal currentPropertyPrice,
        Double annualPropertyAppreciationPercent,
        BigDecimal ownedMonthlyUtilities,
        Double annualMaintenancePercent,
        Integer applicantAge,
        Integer partnerAge,
        @JsonProperty("assumeMarriedAtPurchase") Boolean assumeMarriedAtPurchase,
        @JsonProperty("isMarried") Boolean isMarried,
        Integer existingChildren,
        Integer plannedChildren,
        @JsonProperty("isFirstHome") Boolean isFirstHome,
        PropertyType propertyType,
        @JsonProperty("isNewBuild") Boolean isNewBuild,
        Integer floorAreaSqm,
        @JsonProperty("isPreferredRuralSettlement") Boolean isPreferredRuralSettlement,
        String energyRating,
        BigDecimal netMonthlyIncome,
        BigDecimal existingMonthlyDebt,
        Integer evaluationHorizonMonths,
        Integer maxWaitMonthsToSimulate,
        Integer preferredTermYears,
        BigDecimal marketInterestRate,
        BigDecimal existingOtherPropertyValue
) {}

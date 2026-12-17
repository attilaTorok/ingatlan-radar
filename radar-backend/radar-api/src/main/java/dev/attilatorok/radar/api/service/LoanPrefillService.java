package dev.attilatorok.radar.api.service;

import dev.attilatorok.radar.loan.dto.LoanDefaults;
import dev.attilatorok.radar.loan.dto.LoanRecommendationRequest;
import dev.attilatorok.radar.loan.dto.RentVsBuyRequest;
import dev.attilatorok.radar.property.entity.PropertyListing;
import dev.attilatorok.radar.property.service.PropertyService;
import dev.attilatorok.radar.savings.entity.SavingsProfile;
import dev.attilatorok.radar.savings.service.SavingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Fills omitted loan-simulation fields from the singleton savings profile
 * and, when a listing id is present, from the scraped property text fields.
 * Explicit request values always win.
 */
@Service
@RequiredArgsConstructor
public class LoanPrefillService {

    private final SavingsService savingsService;
    private final PropertyService propertyService;

    public LoanDefaults defaults() {
        SavingsProfile profile = savingsService.getProfile();
        BigDecimal savings = nz(profile.getCurrentSavings());
        BigDecimal partner = nz(profile.getPartnerContribution());
        BigDecimal fundamenta = nz(profile.getFundamentaAmount());
        return new LoanDefaults(
                savings,
                partner,
                fundamenta,
                savings.add(partner).add(fundamenta),
                nz(profile.getMonthlyContribution()),
                savingsService.weightedAnnualYieldPercent(),
                profile.getApplicantAge(),
                profile.getPartnerAge(),
                Boolean.TRUE.equals(profile.getIsMarried()),
                profile.getExistingChildren(),
                profile.getPlannedChildren(),
                profile.getIsFirstHome() == null || profile.getIsFirstHome(),
                nz(profile.getNetHouseholdIncome()),
                nz(profile.getExistingMonthlyDebt()));
    }

    public LoanRecommendationRequest fillRecommend(LoanRecommendationRequest in) {
        if (in == null) {
            in = new LoanRecommendationRequest(
                    null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
        SavingsProfile profile = savingsService.getProfile();
        ResolvedListing listing = resolve(in.propertyId(), in.propertyPrice(), in.floorAreaSqm(), in.city());
        BigDecimal cash = in.availableCashEquity() != null
                ? in.availableCashEquity()
                : nz(profile.getCurrentSavings()).add(nz(profile.getPartnerContribution())).add(nz(profile.getFundamentaAmount()));
        return new LoanRecommendationRequest(
                in.propertyId(),
                listing.price(),
                listing.sqm(),
                in.propertyType(),
                in.isNewBuild(),
                in.isPreferredRuralSettlement(),
                in.energyRating(),
                listing.city(),
                cash,
                in.netMonthlyIncome() != null ? in.netMonthlyIncome() : nz(profile.getNetHouseholdIncome()),
                in.existingMonthlyDebt() != null ? in.existingMonthlyDebt() : nz(profile.getExistingMonthlyDebt()),
                in.assumeMarriedAtPurchase(),
                in.isMarried() != null ? in.isMarried() : profile.getIsMarried(),
                in.applicantAge() != null ? in.applicantAge() : profile.getApplicantAge(),
                in.partnerAge() != null ? in.partnerAge() : profile.getPartnerAge(),
                in.existingChildren() != null ? in.existingChildren() : profile.getExistingChildren(),
                in.plannedChildren() != null ? in.plannedChildren() : profile.getPlannedChildren(),
                in.isFirstHome() != null ? in.isFirstHome() : profile.getIsFirstHome(),
                in.existingOtherPropertyValue(),
                in.preferredTermYears(),
                in.marketInterestRate());
    }

    public RentVsBuyRequest fillRentVsBuy(RentVsBuyRequest in) {
        if (in == null) {
            in = new RentVsBuyRequest(
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null,
                    null, null);
        }
        SavingsProfile profile = savingsService.getProfile();
        LoanDefaults defaults = defaults();
        ResolvedListing listing = resolve(in.propertyId(), in.currentPropertyPrice(), in.floorAreaSqm(), null);
        return new RentVsBuyRequest(
                in.propertyId(),
                in.currentMonthlyRent(),
                in.currentMonthlyRentUtilities(),
                in.annualRentInflationPercent(),
                in.userCurrentSavings() != null ? in.userCurrentSavings() : defaults.userCurrentSavings(),
                in.partnerFixedContribution() != null ? in.partnerFixedContribution() : defaults.partnerFixedContribution(),
                in.userMonthlySavingsContribution() != null ? in.userMonthlySavingsContribution() : defaults.userMonthlySavingsContribution(),
                in.annualSavingsYieldPercent() != null ? in.annualSavingsYieldPercent() : defaults.annualSavingsYieldPercent(),
                listing.price(),
                in.annualPropertyAppreciationPercent(),
                in.ownedMonthlyUtilities(),
                in.annualMaintenancePercent(),
                in.applicantAge() != null ? in.applicantAge() : profile.getApplicantAge(),
                in.partnerAge() != null ? in.partnerAge() : profile.getPartnerAge(),
                in.assumeMarriedAtPurchase(),
                in.isMarried() != null ? in.isMarried() : profile.getIsMarried(),
                in.existingChildren() != null ? in.existingChildren() : profile.getExistingChildren(),
                in.plannedChildren() != null ? in.plannedChildren() : profile.getPlannedChildren(),
                in.isFirstHome() != null ? in.isFirstHome() : profile.getIsFirstHome(),
                in.propertyType(),
                in.isNewBuild(),
                listing.sqm(),
                in.isPreferredRuralSettlement(),
                in.energyRating(),
                in.netMonthlyIncome() != null ? in.netMonthlyIncome() : nz(profile.getNetHouseholdIncome()),
                in.existingMonthlyDebt() != null ? in.existingMonthlyDebt() : nz(profile.getExistingMonthlyDebt()),
                in.evaluationHorizonMonths(),
                in.maxWaitMonthsToSimulate(),
                in.preferredTermYears(),
                in.marketInterestRate(),
                in.existingOtherPropertyValue(),
                in.rentSteps(),
                in.asOfDate());
    }

    private ResolvedListing resolve(String propertyId, BigDecimal price, Integer sqm, String city) {
        if (propertyId == null || propertyId.isBlank()) {
            return new ResolvedListing(price, sqm, city);
        }
        PropertyListing listing = propertyService.getById(propertyId);
        BigDecimal resolvedPrice = price != null ? price : ListingFacts.parsePrice(listing.getLatestPrice());
        Integer resolvedSqm = sqm != null ? sqm : ListingFacts.parseSqm(listing.getSize());
        String resolvedCity = city != null ? city : ListingFacts.city(listing.getLocation());
        return new ResolvedListing(resolvedPrice, resolvedSqm, resolvedCity);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private record ResolvedListing(BigDecimal price, Integer sqm, String city) {}
}

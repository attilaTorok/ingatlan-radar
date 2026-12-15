package dev.attilatorok.radar.loan.model;

import dev.attilatorok.radar.loan.dto.LoanRecommendationRequest;

import java.math.BigDecimal;

/**
 * Normalised borrower, property and pricing inputs for eligibility and optimisation.
 * Missing request fields fall back to the single-user defaults.
 */
public record SubsidyContext(
        BigDecimal propertyPrice,
        Integer floorAreaSqm,
        PropertyType propertyType,
        boolean newBuild,
        boolean rural,
        String energyRating,
        BigDecimal availableCash,
        BigDecimal netIncome,
        BigDecimal existingDebt,
        boolean profileMarried,
        boolean assumeMarriedAtPurchase,
        int applicantAge,
        int partnerAge,
        int existingChildren,
        int plannedChildren,
        boolean firstHome,
        BigDecimal existingOtherPropertyValue,
        int preferredTermYears,
        BigDecimal marketInterestRate,
        boolean sqmKnown
) {

    public static SubsidyContext from(LoanRecommendationRequest r) {
        LoanRecommendationRequest in = r == null
                ? new LoanRecommendationRequest(
                null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null)
                : r;
        Integer sqm = in.floorAreaSqm();
        boolean sqmKnown = sqm != null && sqm > 0;
        return new SubsidyContext(
                nz(in.propertyPrice()),
                sqm,
                in.propertyType() == null ? PropertyType.FLAT : in.propertyType(),
                Boolean.TRUE.equals(in.isNewBuild()),
                Boolean.TRUE.equals(in.isPreferredRuralSettlement()),
                in.energyRating(),
                nz(in.availableCashEquity()),
                nz(in.netMonthlyIncome()),
                nz(in.existingMonthlyDebt()),
                Boolean.TRUE.equals(in.isMarried()),
                Boolean.TRUE.equals(in.assumeMarriedAtPurchase()),
                in.applicantAge() == null ? 30 : in.applicantAge(),
                in.partnerAge() == null ? 26 : in.partnerAge(),
                in.existingChildren() == null ? 0 : Math.max(0, in.existingChildren()),
                in.plannedChildren() == null ? 0 : Math.max(0, Math.min(3, in.plannedChildren())),
                in.isFirstHome() == null || in.isFirstHome(),
                in.existingOtherPropertyValue(),
                in.preferredTermYears() == null || in.preferredTermYears() <= 0 ? 25 : in.preferredTermYears(),
                in.marketInterestRate() == null ? new BigDecimal("6.75") : in.marketInterestRate(),
                sqmKnown);
    }

    public boolean effectiveMarried() {
        return profileMarried || assumeMarriedAtPurchase;
    }

    public int youngerAge() {
        return Math.min(applicantAge, partnerAge);
    }

    public int childCount() {
        return existingChildren + plannedChildren;
    }

    public SubsidyContext withPrice(BigDecimal price) {
        return new SubsidyContext(
                price, floorAreaSqm, propertyType, newBuild, rural, energyRating,
                availableCash, netIncome, existingDebt, profileMarried, assumeMarriedAtPurchase,
                applicantAge, partnerAge, existingChildren, plannedChildren, firstHome,
                existingOtherPropertyValue, preferredTermYears, marketInterestRate, sqmKnown);
    }

    public SubsidyContext withPurchaseState(BigDecimal price, BigDecimal cash, int applicant, int partner) {
        return new SubsidyContext(
                price, floorAreaSqm, propertyType, newBuild, rural, energyRating,
                cash, netIncome, existingDebt, profileMarried, assumeMarriedAtPurchase,
                applicant, partner, existingChildren, plannedChildren, firstHome,
                existingOtherPropertyValue, preferredTermYears, marketInterestRate, sqmKnown);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}

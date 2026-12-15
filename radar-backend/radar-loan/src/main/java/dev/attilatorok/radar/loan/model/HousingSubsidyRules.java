package dev.attilatorok.radar.loan.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 2026 Hungarian housing-subsidy eligibility, caps and JTM limits.
 * Payment maths stay in the loan calculators; this class only decides
 * whether a product may be used and at what statutory ceiling.
 */
public final class HousingSubsidyRules {

    public static final BigDecimal WEKERLE_MAX = new BigDecimal("50000000");
    public static final BigDecimal WEKERLE_SQM_CAP = new BigDecimal("1500000");
    public static final BigDecimal FLAT_PRICE_CAP = new BigDecimal("100000000");
    public static final BigDecimal HOUSE_PRICE_CAP = new BigDecimal("150000000");
    public static final BigDecimal OTHER_PROPERTY_EXCEPTION = new BigDecimal("30000000");
    public static final BigDecimal JTM_HIGH_INCOME = new BigDecimal("800000");
    public static final BigDecimal BABAVARO_MAX = new BigDecimal("11000000");
    public static final BigDecimal BABAVARO_EQUITY_RATIO = new BigDecimal("0.75");
    public static final BigDecimal TRANSFER_TAX_RATE = new BigDecimal("0.04");
    public static final BigDecimal LEGAL_COST_RATE = new BigDecimal("0.005");
    public static final BigDecimal FORGIVENESS_PER_CHILD = new BigDecimal("10000000");

    private HousingSubsidyRules() {}

    public record Eligibility(boolean eligible, List<String> reasons) {
        public static Eligibility ok() {
            return new Eligibility(true, List.of());
        }

        public static Eligibility no(List<String> reasons) {
            return new Eligibility(false, List.copyOf(reasons));
        }
    }

    public static Eligibility wekerle(SubsidyContext ctx) {
        List<String> reasons = new ArrayList<>();
        if (ctx.applicantAge() < 18 || ctx.applicantAge() > 45) {
            reasons.add("Az igénylőnek 18 és 45 év közöttinek kell lennie a Wekerle Pluszhoz.");
        }
        if (ctx.partnerAge() < 18 || ctx.partnerAge() > 45) {
            reasons.add("A társigénylőnek 18 és 45 év közöttinek kell lennie a Wekerle Pluszhoz.");
        }
        if (!ctx.firstHome()) {
            BigDecimal other = ctx.existingOtherPropertyValue();
            if (other == null || other.compareTo(OTHER_PROPERTY_EXCEPTION) > 0) {
                reasons.add("A Wekerle Plusz első lakásra jár, kivéve ha a meglévő ingatlan értéke legfeljebb 30 M Ft.");
            }
        }
        BigDecimal cap = ctx.propertyType() == PropertyType.HOUSE ? HOUSE_PRICE_CAP : FLAT_PRICE_CAP;
        if (ctx.propertyPrice().compareTo(cap) > 0) {
            reasons.add(ctx.propertyType() == PropertyType.HOUSE
                    ? "A ház ára meghaladja a 150 M Ft-os Wekerle Plusz plafont."
                    : "A lakás ára meghaladja a 100 M Ft-os Wekerle Plusz plafont.");
        }
        if (ctx.sqmKnown()) {
            BigDecimal perSqm = ctx.propertyPrice().divide(BigDecimal.valueOf(ctx.floorAreaSqm()), 0, RoundingMode.HALF_UP);
            if (perSqm.compareTo(WEKERLE_SQM_CAP) > 0) {
                reasons.add("A négyzetméterár meghaladja az 1,5 M Ft/m²-es Wekerle Plusz plafont.");
            }
        }
        return reasons.isEmpty() ? Eligibility.ok() : Eligibility.no(reasons);
    }

    public static Eligibility csok(SubsidyContext ctx) {
        List<String> reasons = new ArrayList<>();
        if (!ctx.effectiveMarried()) {
            reasons.add("A CSOK Plusz csak házaspároknak jár.");
        }
        if (ctx.plannedChildren() < 1) {
            reasons.add("A CSOK Pluszhoz legalább egy vállalt gyermek szükséges.");
        }
        if (ctx.youngerAge() >= 41) {
            reasons.add("A CSOK Pluszhoz a fiatalabb félnek 41 év alattinak kell lennie.");
        }
        BigDecimal cap = ctx.firstHome() ? FLAT_PRICE_CAP : HOUSE_PRICE_CAP;
        if (ctx.propertyPrice().compareTo(cap) > 0) {
            reasons.add(ctx.firstHome()
                    ? "Első közös lakásnál a CSOK Plusz értékhatára 100 M Ft."
                    : "A CSOK Plusz értékhatára 150 M Ft.");
        }
        return reasons.isEmpty() ? Eligibility.ok() : Eligibility.no(reasons);
    }

    public static Eligibility babavaro(SubsidyContext ctx) {
        List<String> reasons = new ArrayList<>();
        if (!ctx.effectiveMarried()) {
            reasons.add("A Babaváró csak házaspároknak jár.");
        }
        if (ctx.youngerAge() >= 35) {
            reasons.add("A Babaváróhoz a fiatalabb félnek 35 év alattinak kell lennie.");
        }
        return reasons.isEmpty() ? Eligibility.ok() : Eligibility.no(reasons);
    }

    public static Eligibility falusi(SubsidyContext ctx) {
        List<String> reasons = new ArrayList<>();
        if (!ctx.rural()) {
            reasons.add("A Falusi CSOK csak preferált kistelepülésen jár.");
        }
        if (ctx.childCount() < 1) {
            reasons.add("A Falusi CSOK-hoz legalább egy gyermek (meglévő vagy vállalt) szükséges.");
        }
        return reasons.isEmpty() ? Eligibility.ok() : Eligibility.no(reasons);
    }

    public static BigDecimal wekerleRate(SubsidyContext ctx) {
        return ctx.newBuild() ? new BigDecimal("3") : new BigDecimal("5");
    }

    public static BigDecimal piaciRate(SubsidyContext ctx) {
        BigDecimal rate = ctx.marketInterestRate();
        if (greenEnergy(ctx.energyRating())) {
            rate = rate.subtract(new BigDecimal("0.5"));
        }
        if (rate.signum() < 0) rate = BigDecimal.ZERO;
        return rate;
    }

    public static boolean greenEnergy(String rating) {
        if (rating == null || rating.isBlank()) return false;
        String r = rating.trim().toUpperCase().replace(" ", "");
        return r.equals("A+") || r.equals("A++") || r.equals("A+++");
    }

    public static BigDecimal csokMax(SubsidyContext ctx) {
        int n = ctx.childCount();
        if (n >= 3) return new BigDecimal("50000000");
        if (n == 2) return new BigDecimal("30000000");
        return new BigDecimal("15000000");
    }

    public static BigDecimal falusiGrant(SubsidyContext ctx) {
        int n = ctx.childCount();
        if (n >= 3) return new BigDecimal("15000000");
        if (n == 2) return new BigDecimal("4000000");
        if (n == 1) return new BigDecimal("1000000");
        return BigDecimal.ZERO;
    }

    public static BigDecimal falusiLoanMax(SubsidyContext ctx) {
        int n = ctx.childCount();
        if (n >= 3) return new BigDecimal("15000000");
        if (n == 2) return new BigDecimal("10000000");
        return BigDecimal.ZERO;
    }

    /** 10% for a first home when the applicant is under 41, otherwise 20%. */
    public static BigDecimal minDownPaymentRatio(SubsidyContext ctx) {
        if (ctx.firstHome() && ctx.applicantAge() < 41) return new BigDecimal("0.10");
        return new BigDecimal("0.20");
    }

    /**
     * 60% only when income is at least 800,000 HUF and every mortgage
     * (Babaváró excluded) is fixed for at least 10 years. Otherwise 50%.
     */
    public static BigDecimal jtmLimitRatio(BigDecimal income, boolean mortgagesFixedTenYears) {
        if (income != null
                && income.compareTo(JTM_HIGH_INCOME) >= 0
                && mortgagesFixedTenYears) {
            return new BigDecimal("0.60");
        }
        return new BigDecimal("0.50");
    }

    public static BigDecimal expectedCsokForgiveness(int plannedChildren) {
        int extra = Math.max(0, plannedChildren - 1);
        return FORGIVENESS_PER_CHILD.multiply(BigDecimal.valueOf(Math.min(extra, 2)));
    }
}

package dev.attilatorok.radar.loan;

import dev.attilatorok.radar.loan.calculator.BabaVaroCalculator;
import dev.attilatorok.radar.loan.calculator.CsokPluszCalculator;
import dev.attilatorok.radar.loan.calculator.FalusiCsokCalculator;
import dev.attilatorok.radar.loan.calculator.FalusiCsokHitelCalculator;
import dev.attilatorok.radar.loan.calculator.PiaciHitelCalculator;
import dev.attilatorok.radar.loan.calculator.WekerlePluszCalculator;
import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.dto.LoanRecommendationRequest;
import dev.attilatorok.radar.loan.dto.LoanRecommendationResult;
import dev.attilatorok.radar.loan.dto.RecommendedStrategy;
import dev.attilatorok.radar.loan.entity.LoanType;
import dev.attilatorok.radar.loan.model.HousingSubsidyRules;
import dev.attilatorok.radar.loan.model.PropertyType;
import dev.attilatorok.radar.loan.model.SubsidyContext;
import dev.attilatorok.radar.loan.service.LoanCalculatorService;
import dev.attilatorok.radar.loan.service.LoanOptimizerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubsidyRulesTest {

    private LoanOptimizerService optimizer;
    private CsokPluszCalculator csok;
    private BabaVaroCalculator babavaro;

    @BeforeEach
    void setUp() {
        LoanCalculatorService calculators = new LoanCalculatorService(List.of(
                new BabaVaroCalculator(),
                new CsokPluszCalculator(),
                new WekerlePluszCalculator(),
                new FalusiCsokCalculator(),
                new FalusiCsokHitelCalculator(),
                new PiaciHitelCalculator()));
        optimizer = new LoanOptimizerService(calculators);
        csok = new CsokPluszCalculator();
        babavaro = new BabaVaroCalculator();
    }

    @Test
    void wekerleRateIsThreeForNewBuildAndFiveForResale() {
        LoanRecommendationResult fresh = optimizer.recommend(base()
                .newBuild(true)
                .build(), false);
        LoanRecommendationResult used = optimizer.recommend(base().newBuild(false).build(), false);

        assertEquals(0, new BigDecimal("3").compareTo(rate(fresh, LoanType.WEKERLE_PLUSZ)));
        assertEquals(0, new BigDecimal("5").compareTo(rate(used, LoanType.WEKERLE_PLUSZ)));
        assertTrue(fresh.strategies().stream().noneMatch(s -> has(s, LoanType.CSOK_PLUSZ)
                && has(s, LoanType.WEKERLE_PLUSZ)));
    }

    @Test
    void wekerleRejectsSqmCapPriceCapAndAgeWhileAllowingUnmarriedBuyers() {
        SubsidyContext unmarried = context(base().married(false).assumeMarried(false).planned(0).build());
        assertTrue(HousingSubsidyRules.wekerle(unmarried).eligible());
        assertFalse(HousingSubsidyRules.csok(unmarried).eligible());

        SubsidyContext tooOld = context(base().applicantAge(46).partnerAge(40).build());
        assertFalse(HousingSubsidyRules.wekerle(tooOld).eligible());

        SubsidyContext flatTooDear = context(base().price("120000000").type(PropertyType.FLAT).sqm(100).build());
        assertFalse(HousingSubsidyRules.wekerle(flatTooDear).eligible());

        SubsidyContext houseOk = context(base().price("120000000").type(PropertyType.HOUSE).sqm(120).build());
        assertTrue(HousingSubsidyRules.wekerle(houseOk).eligible());

        SubsidyContext houseTooDear = context(base().price("160000000").type(PropertyType.HOUSE).sqm(200).build());
        assertFalse(HousingSubsidyRules.wekerle(houseTooDear).eligible());

        SubsidyContext sqmCap = context(base().price("80000000").sqm(50).build());
        assertFalse(HousingSubsidyRules.wekerle(sqmCap).eligible());
    }

    @Test
    void csokYearOneIsInterestOnlyAndForgivesTenMillionOnSecondAndThirdChild() {
        LoanComponentResult one = csok.calculate(new LoanComponentRequest(
                LoanType.CSOK_PLUSZ, new BigDecimal("15000000"), 25, null, 0, 1, 0, null));
        assertEquals(0, new BigDecimal("37500").compareTo(one.getMonthlyPaymentYear1()));
        assertTrue(one.getMonthlyPaymentFromYear2().compareTo(one.getMonthlyPaymentYear1()) > 0);

        LoanComponentResult second = csok.calculate(new LoanComponentRequest(
                LoanType.CSOK_PLUSZ, new BigDecimal("30000000"), 25, null, 0, 2, 2, null));
        assertEquals(0, new BigDecimal("10000000").compareTo(second.getTotalForgiven()));

        LoanComponentResult third = csok.calculate(new LoanComponentRequest(
                LoanType.CSOK_PLUSZ, new BigDecimal("50000000"), 25, null, 0, 3, 3, null));
        assertEquals(0, new BigDecimal("20000000").compareTo(third.getTotalForgiven()));

        LoanRecommendationResult mix = optimizer.recommend(base()
                .married(false)
                .assumeMarried(true)
                .planned(2)
                .existing(0)
                .build(), false);
        assertTrue(mix.strategies().stream().anyMatch(s ->
                has(s, LoanType.CSOK_PLUSZ) && s.transferTaxSaved().signum() > 0));
        assertTrue(mix.strategies().stream().noneMatch(s ->
                has(s, LoanType.CSOK_PLUSZ) && has(s, LoanType.WEKERLE_PLUSZ)));
    }

    @Test
    void babavaroCountsSeventyFivePercentTowardDownPaymentAndForgivesPrincipal() {
        LoanComponentResult second = babavaro.calculate(new LoanComponentRequest(
                LoanType.BABAVARO, new BigDecimal("11000000"), 20, null, 0, 2, 2, null));
        assertEquals(0, new BigDecimal("3300000").compareTo(second.getTotalForgiven()));

        LoanComponentResult third = babavaro.calculate(new LoanComponentRequest(
                LoanType.BABAVARO, new BigDecimal("11000000"), 20, null, 0, 3, 3, null));
        assertEquals(0, new BigDecimal("11000000").compareTo(third.getTotalForgiven()));

        LoanRecommendationResult thinCash = optimizer.recommend(base()
                .price("40000000")
                .cash("1000000")
                .sqm(80)
                .married(false)
                .assumeMarried(true)
                .planned(0)
                .applicantAge(30)
                .build(), false);
        assertTrue(thinCash.strategies().stream().anyMatch(s -> has(s, LoanType.BABAVARO)));

        LoanRecommendationResult stillShort = optimizer.recommend(base()
                .price("60000000")
                .cash("0")
                .sqm(80)
                .applicantAge(42)
                .partnerAge(26)
                .assumeMarried(true)
                .planned(0)
                .build(), false);
        assertTrue(stillShort.strategies().isEmpty() || stillShort.strategies().stream()
                .noneMatch(RecommendedStrategy::jtmCompliant));
        assertTrue(stillShort.warnings().stream().anyMatch(w -> w.contains("önerő"))
                || stillShort.strategies().isEmpty());
    }

    private static BigDecimal rate(LoanRecommendationResult result, LoanType type) {
        return result.strategies().stream()
                .flatMap(s -> s.components().stream())
                .filter(c -> c.getLoanType() == type)
                .map(LoanComponentResult::getInterestRatePercent)
                .findFirst()
                .orElseThrow();
    }

    private static boolean has(RecommendedStrategy strategy, LoanType type) {
        return strategy.components().stream().anyMatch(c -> c.getLoanType() == type);
    }

    private static SubsidyContext context(LoanRecommendationRequest request) {
        return SubsidyContext.from(request);
    }

    private static RequestBuilder base() {
        return new RequestBuilder();
    }

    /** Small builder so each test only overrides the fields it cares about. */
    private static final class RequestBuilder {
        private BigDecimal price = new BigDecimal("65000000");
        private Integer sqm = 70;
        private PropertyType type = PropertyType.FLAT;
        private boolean newBuild;
        private BigDecimal cash = new BigDecimal("20000000");
        private BigDecimal income = new BigDecimal("2000000");
        private boolean married;
        private boolean assumeMarried;
        private int applicant = 30;
        private int partner = 26;
        private int existing;
        private int planned;
        private boolean firstHome = true;

        RequestBuilder price(String value) { price = new BigDecimal(value); return this; }
        RequestBuilder sqm(int value) { sqm = value; return this; }
        RequestBuilder type(PropertyType value) { type = value; return this; }
        RequestBuilder newBuild(boolean value) { newBuild = value; return this; }
        RequestBuilder cash(String value) { cash = new BigDecimal(value); return this; }
        RequestBuilder married(boolean value) { married = value; return this; }
        RequestBuilder assumeMarried(boolean value) { assumeMarried = value; return this; }
        RequestBuilder applicantAge(int value) { applicant = value; return this; }
        RequestBuilder partnerAge(int value) { partner = value; return this; }
        RequestBuilder existing(int value) { existing = value; return this; }
        RequestBuilder planned(int value) { planned = value; return this; }

        LoanRecommendationRequest build() {
            return new LoanRecommendationRequest(
                    null, price, sqm, type, newBuild, false, null, null,
                    cash, income, BigDecimal.ZERO, assumeMarried, married,
                    applicant, partner, existing, planned, firstHome,
                    null, 25, new BigDecimal("6.75"));
        }
    }
}

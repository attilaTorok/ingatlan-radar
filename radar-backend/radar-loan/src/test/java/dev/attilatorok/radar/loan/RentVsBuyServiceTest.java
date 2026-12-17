package dev.attilatorok.radar.loan;

import dev.attilatorok.radar.loan.calculator.BabaVaroCalculator;
import dev.attilatorok.radar.loan.calculator.CsokPluszCalculator;
import dev.attilatorok.radar.loan.calculator.FalusiCsokCalculator;
import dev.attilatorok.radar.loan.calculator.FalusiCsokHitelCalculator;
import dev.attilatorok.radar.loan.calculator.PiaciHitelCalculator;
import dev.attilatorok.radar.loan.calculator.WekerlePluszCalculator;
import dev.attilatorok.radar.loan.dto.MonthlyPurchaseTimingPoint;
import dev.attilatorok.radar.loan.dto.MonthlyTrajectoryPoint;
import dev.attilatorok.radar.loan.dto.RentStep;
import dev.attilatorok.radar.loan.dto.RentVsBuyRequest;
import dev.attilatorok.radar.loan.dto.RentVsBuyResult;
import dev.attilatorok.radar.loan.model.PropertyType;
import dev.attilatorok.radar.loan.service.LoanCalculatorService;
import dev.attilatorok.radar.loan.service.LoanOptimizerService;
import dev.attilatorok.radar.loan.service.RentVsBuyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RentVsBuyServiceTest {

    private RentVsBuyService service;

    @BeforeEach
    void setUp() {
        LoanCalculatorService calculators = new LoanCalculatorService(List.of(
                new BabaVaroCalculator(),
                new CsokPluszCalculator(),
                new WekerlePluszCalculator(),
                new FalusiCsokCalculator(),
                new FalusiCsokHitelCalculator(),
                new PiaciHitelCalculator()));
        service = new RentVsBuyService(new LoanOptimizerService(calculators));
    }

    @Test
    void userSavingsCompoundAndPartnerLumpSumDoesNot() {
        RentVsBuyResult result = service.simulate(request(
                new BigDecimal("20000000"),
                new BigDecimal("1000000"),
                new BigDecimal("5000000"),
                new BigDecimal("100000"),
                0.0,
                new BigDecimal("65000000"),
                0.0,
                30,
                26,
                24,
                12));

        MonthlyPurchaseTimingPoint month12 = result.timingComparisonSeries().stream()
                .filter(p -> p.waitMonths() == 12)
                .findFirst()
                .orElseThrow();
        assertEquals(0, new BigDecimal("7200000").compareTo(month12.projectedTotalEquity()));
        MonthlyPurchaseTimingPoint today = result.timingComparisonSeries().get(0);
        assertEquals(0, new BigDecimal("185000").compareTo(today.rentPlusUtilities()));
        assertEquals(0, BigDecimal.ZERO.compareTo(result.wealthTrajectories().get(0).buyNowInterest()));
    }

    @Test
    void detectsPriceCapCliffAndABuyVersusRentBreakEven() {
        RentVsBuyResult cliff = service.simulate(request(
                new BigDecimal("99000000"),
                new BigDecimal("40000000"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                0.0,
                new BigDecimal("99000000"),
                12.0,
                30,
                26,
                36,
                12));

        assertTrue(cliff.cliffAlerts().stream().anyMatch(alert ->
                alert.month() == 2 && alert.message().contains("100M")));

        RentVsBuyResult race = service.simulate(new RentVsBuyRequest(
                null,
                new BigDecimal("400000"),
                BigDecimal.ZERO,
                0.0,
                new BigDecimal("25000000"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                0.0,
                new BigDecimal("20000000"),
                0.0,
                BigDecimal.ZERO,
                0.0,
                30,
                26,
                false,
                false,
                0,
                0,
                true,
                PropertyType.FLAT,
                false,
                80,
                false,
                null,
                new BigDecimal("2000000"),
                BigDecimal.ZERO,
                36,
                6,
                25,
                new BigDecimal("6.75"),
                null,
                null,
                null));

        assertNotNull(race.immediateBuyBreakEvenMonth());
        assertTrue(race.immediateBuyBreakEvenMonth() >= 1 && race.immediateBuyBreakEvenMonth() <= 8);
        assertNotNull(race.optimalPurchaseMonth());
    }

    private RentVsBuyRequest request(BigDecimal price,
                                     BigDecimal savings,
                                     BigDecimal partner,
                                     BigDecimal monthly,
                                     double yieldPercent,
                                     BigDecimal propertyPrice,
                                     double appreciationPercent,
                                     int applicant,
                                     int partnerAge,
                                     int horizon,
                                     int maxWait) {
        return new RentVsBuyRequest(
                null,
                new BigDecimal("150000"),
                new BigDecimal("35000"),
                0.0,
                savings,
                partner,
                monthly,
                yieldPercent,
                propertyPrice,
                appreciationPercent,
                new BigDecimal("45000"),
                0.5,
                applicant,
                partnerAge,
                false,
                false,
                0,
                0,
                true,
                PropertyType.FLAT,
                false,
                80,
                false,
                null,
                new BigDecimal("2000000"),
                BigDecimal.ZERO,
                horizon,
                maxWait,
                25,
                new BigDecimal("6.75"),
                null,
                null,
                null);
    }

    @Test
    void leaseStepsReplaceInflationAndPrincipalIsNotSunkCost() {
        RentVsBuyResult result = service.simulate(new RentVsBuyRequest(
                null,
                new BigDecimal("110000"),
                BigDecimal.ZERO,
                99.0,
                new BigDecimal("8000000"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                0.0,
                new BigDecimal("40000000"),
                0.0,
                BigDecimal.ZERO,
                0.0,
                30,
                26,
                false,
                false,
                0,
                0,
                true,
                PropertyType.FLAT,
                false,
                60,
                false,
                null,
                new BigDecimal("2000000"),
                BigDecimal.ZERO,
                120,
                2,
                25,
                new BigDecimal("6.75"),
                null,
                java.util.List.of(
                        new RentStep("2024-03", new BigDecimal("110000")),
                        new RentStep("2026-07", new BigDecimal("120000")),
                        new RentStep("2027-01", new BigDecimal("150000"))),
                "2026-12-16"));

        assertEquals(0, new BigDecimal("3680000").compareTo(result.rentAlreadyPaid()));
        MonthlyPurchaseTimingPoint january = result.timingComparisonSeries().stream()
                .filter(p -> p.waitMonths() == 1)
                .findFirst()
                .orElseThrow();
        assertEquals(0, new BigDecimal("150000").compareTo(january.rentPlusUtilities()));

        MonthlyTrajectoryPoint purchase = result.wealthTrajectories().get(0);
        MonthlyTrajectoryPoint next = result.wealthTrajectories().get(1);
        BigDecimal sunkIncrease = next.cumulativeOwnershipSunk().subtract(purchase.cumulativeOwnershipSunk());
        assertTrue(next.cumulativePrincipalPaid().compareTo(new BigDecimal("1000")) > 0);
        assertTrue(sunkIncrease.subtract(next.buyNowInterest()).abs().compareTo(BigDecimal.ONE) <= 0);
    }
}

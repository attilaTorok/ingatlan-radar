package dev.attilatorok.radar.loan.calculator;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.entity.LoanType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Calculator for <b>Wekerle+</b> (formerly OtthonStart).
 *
 * <h2>Key parameters</h2>
 * <ul>
 *   <li>Interest: <b>5 %</b> for existing homes, <b>3 %</b> for new builds.
 *       The rate comes from {@code interestRatePercent} when set; otherwise 5 %.</li>
 *   <li>Maximum amount: <b>50 000 000 HUF</b>.</li>
 *   <li>Maximum term: <b>25 years</b>.</li>
 *   <li>Minimum down payment: <b>10 %</b> of property value.</li>
 *   <li>Property value caps: max 100 M HUF (flat) / 150 M HUF (house).</li>
 *   <li>No child-based events.</li>
 * </ul>
 */
@Component
public class OtthonStartCalculator implements LoanTypeCalculator {

    private static final BigDecimal DEFAULT_RATE  = new BigDecimal("5");
    private static final BigDecimal MAX_AMOUNT    = new BigDecimal("50000000");
    private static final int        MAX_TERM_YEARS = 25;

    @Override
    public LoanType getSupportedType() {
        return LoanType.OTTHON_START;
    }

    @Override
    public LoanComponentResult calculate(LoanComponentRequest comp) {
        BigDecimal principal  = cap(orElse(comp.requestedAmount(), MAX_AMOUNT), MAX_AMOUNT);
        int        termYears  = cap(orElse(comp.termYears(), MAX_TERM_YEARS), MAX_TERM_YEARS);
        int        termMonths = termYears * 12;
        BigDecimal rate       = comp.interestRatePercent() != null ? comp.interestRatePercent() : DEFAULT_RATE;

        BigDecimal monthly   = annuity(principal, rate, termMonths);
        BigDecimal totalBase = monthly.multiply(BigDecimal.valueOf(termMonths));

        return LoanComponentResult.builder()
                .loanType(LoanType.OTTHON_START)
                .loanTypeName(LoanType.OTTHON_START.displayName)
                .approvedAmount(principal)
                .interestRatePercent(rate)
                .termYears(termYears)
                .termMonths(termMonths)
                .typeMaxAmount(MAX_AMOUNT)
                .amountCapped(orElse(comp.requestedAmount(), MAX_AMOUNT).compareTo(MAX_AMOUNT) > 0)
                .monthlyPaymentBase(monthly)
                .totalRepaymentBase(totalBase)
                .monthlyPaymentYear1(monthly)
                .monthlyPaymentFromYear2(monthly)
                .events(List.of())
                .totalForgiven(BigDecimal.ZERO)
                .totalPausedMonths(0)
                .effectivePrincipal(principal)
                .effectiveTotalRepayment(totalBase)
                .typeNotes((rate.compareTo(new BigDecimal("3")) == 0 ? "3% (új építésű)" : "5% (használt)")
                        + " kamat, max 50 000 000 HUF, max 25 év futamidő. "
                        + "Min. önerő: 10%. Ingatlan értékhatár: max 100 M HUF (lakás) / "
                        + "150 M HUF (ház). Csak első lakásvásárlóknak. Nincs gyermekkedvezmény.")
                .build();
    }
}


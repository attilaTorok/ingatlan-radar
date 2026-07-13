package dev.attilatorok.radar.loan.calculator;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.entity.LoanType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Calculator for <b>Piaci Hitel</b> (market mortgage, 2026 estimates).
 *
 * <h2>Key parameters</h2>
 * <ul>
 *   <li>Interest: <b>user-defined</b> (2026 bank estimates: 6.5–7.5 %).</li>
 *   <li>Maximum amount: determined by bank / LTV; no statutory cap.</li>
 *   <li>Typical term: 20–30 years.</li>
 *   <li>Minimum down payment: <b>20 %</b> of property value (standard).</li>
 *   <li>No child-based events.</li>
 * </ul>
 *
 * <p>A default rate of <b>7.0 %</b> is used when the component has no explicit
 * {@code interestRatePercent}.</p>
 */
@Component
public class PiaciHitelCalculator implements LoanTypeCalculator {

    private static final BigDecimal DEFAULT_RATE = new BigDecimal("7.0");
    private static final int        DEFAULT_TERM_YEARS = 25;

    @Override
    public LoanType getSupportedType() {
        return LoanType.PIACI;
    }

    @Override
    public LoanComponentResult calculate(LoanComponentRequest comp) {
        BigDecimal rate       = orElse(comp.interestRatePercent(), DEFAULT_RATE);
        BigDecimal principal  = orElse(comp.requestedAmount(), BigDecimal.ZERO);
        int        termYears  = orElse(comp.termYears(), DEFAULT_TERM_YEARS);
        int        termMonths = termYears * 12;

        BigDecimal monthly   = principal.compareTo(BigDecimal.ZERO) > 0
                ? annuity(principal, rate, termMonths)
                : BigDecimal.ZERO;
        BigDecimal totalBase = monthly.multiply(BigDecimal.valueOf(termMonths));

        return LoanComponentResult.builder()
                .loanType(LoanType.PIACI)
                .loanTypeName(LoanType.PIACI.displayName)
                .approvedAmount(principal)
                .interestRatePercent(rate)
                .termYears(termYears)
                .termMonths(termMonths)
                .typeMaxAmount(null)           // no statutory cap
                .amountCapped(false)
                .monthlyPaymentBase(monthly)
                .totalRepaymentBase(totalBase)
                .monthlyPaymentYear1(monthly)
                .monthlyPaymentFromYear2(monthly)
                .events(List.of())
                .totalForgiven(BigDecimal.ZERO)
                .totalPausedMonths(0)
                .effectivePrincipal(principal)
                .effectiveTotalRepayment(totalBase)
                .typeNotes(String.format(
                        "Piaci kamat: %.2f%% (2026-os becslés: 6,5–7,5%%). "
                        + "Min. önerő: 20%%. Nincs törvényi összeghatár – a bank / LTV szabja meg. "
                        + "Nincs gyermekkedvezmény.", rate.doubleValue()))
                .build();
    }
}


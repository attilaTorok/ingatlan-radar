package dev.attilatorok.radar.loan.calculator;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.entity.LoanType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Wekerle Plusz (replaces Otthon Start).
 *
 * <p>3% for a new build, 5% for a resale. The rate is taken from the request
 * when the caller already resolved it; otherwise the resale rate of 5% is used.
 * Max 50 M HUF, max 25 years, standard annuity.</p>
 */
@Component
public class WekerlePluszCalculator implements LoanTypeCalculator {

    private static final BigDecimal DEFAULT_RATE = new BigDecimal("5");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("50000000");
    private static final int MAX_TERM_YEARS = 25;

    @Override
    public LoanType getSupportedType() {
        return LoanType.WEKERLE_PLUSZ;
    }

    @Override
    public LoanComponentResult calculate(LoanComponentRequest comp) {
        BigDecimal principal = cap(orElse(comp.requestedAmount(), MAX_AMOUNT), MAX_AMOUNT);
        int termYears = cap(orElse(comp.termYears(), MAX_TERM_YEARS), MAX_TERM_YEARS);
        int termMonths = termYears * 12;
        BigDecimal rate = comp.interestRatePercent() != null ? comp.interestRatePercent() : DEFAULT_RATE;

        BigDecimal monthly = annuity(principal, rate, termMonths);
        BigDecimal totalBase = monthly.multiply(BigDecimal.valueOf(termMonths));
        String rateLabel = rate.compareTo(new BigDecimal("3")) == 0 ? "3% (új építésű)" : "5% (használt)";

        return LoanComponentResult.builder()
                .loanType(LoanType.WEKERLE_PLUSZ)
                .loanTypeName(LoanType.WEKERLE_PLUSZ.displayName)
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
                .typeNotes(rateLabel + " kamat, max 50 000 000 HUF, max 25 év. "
                        + "Házasság és gyermekvállalás nem feltétel. "
                        + "Nem kombinálható CSOK Plusszal vagy Falusi CSOK-kal. "
                        + "Értékhatár: 1,5 M Ft/m², lakás 100 M Ft, ház 150 M Ft.")
                .build();
    }
}

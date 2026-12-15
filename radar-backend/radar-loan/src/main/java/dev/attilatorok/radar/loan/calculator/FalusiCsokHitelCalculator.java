package dev.attilatorok.radar.loan.calculator;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.entity.LoanType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Optional 3% Falusi CSOK loan.
 * 2 children → max 10 M HUF, 3+ children → max 15 M HUF. No loan for a single child.
 */
@Component
public class FalusiCsokHitelCalculator implements LoanTypeCalculator {

    private static final BigDecimal RATE = new BigDecimal("3");
    private static final BigDecimal MAX_2 = new BigDecimal("10000000");
    private static final BigDecimal MAX_3 = new BigDecimal("15000000");
    private static final int MAX_TERM_YEARS = 25;

    @Override
    public LoanType getSupportedType() {
        return LoanType.FALUSI_CSOK_HITEL;
    }

    @Override
    public LoanComponentResult calculate(LoanComponentRequest comp) {
        int children = orElse(comp.childrenExisting(), 0) + orElse(comp.childrenUndertaken(), 0);
        BigDecimal cap = children >= 3 ? MAX_3 : children == 2 ? MAX_2 : BigDecimal.ZERO;
        BigDecimal principal = cap(orElse(comp.requestedAmount(), cap), cap);
        int termYears = cap(Math.max(orElse(comp.termYears(), MAX_TERM_YEARS), 10), MAX_TERM_YEARS);
        int termMonths = termYears * 12;
        BigDecimal monthly = principal.signum() > 0 ? annuity(principal, RATE, termMonths) : BigDecimal.ZERO;
        BigDecimal total = monthly.multiply(BigDecimal.valueOf(termMonths));

        return LoanComponentResult.builder()
                .loanType(LoanType.FALUSI_CSOK_HITEL)
                .loanTypeName(LoanType.FALUSI_CSOK_HITEL.displayName)
                .approvedAmount(principal)
                .interestRatePercent(RATE)
                .termYears(termYears)
                .termMonths(termMonths)
                .typeMaxAmount(cap)
                .amountCapped(orElse(comp.requestedAmount(), cap).compareTo(cap) > 0)
                .monthlyPaymentBase(monthly)
                .totalRepaymentBase(total)
                .monthlyPaymentYear1(monthly)
                .monthlyPaymentFromYear2(monthly)
                .events(List.of())
                .totalForgiven(BigDecimal.ZERO)
                .totalPausedMonths(0)
                .effectivePrincipal(principal)
                .effectiveTotalRepayment(total)
                .typeNotes("3% kamattámogatott Falusi CSOK hitel. "
                        + "2 gyermek: max 10 M Ft, 3 vagy több: max 15 M Ft. "
                        + "Kombinálható CSOK Plusszal, Wekerle Plusszal nem.")
                .build();
    }
}

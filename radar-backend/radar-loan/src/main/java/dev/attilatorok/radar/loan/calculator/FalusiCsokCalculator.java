package dev.attilatorok.radar.loan.calculator;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.entity.LoanType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Falusi CSOK non-repayable grant.
 * 1 child → 1 M, 2 children → 4 M, 3+ children → 15 M HUF.
 * Also waives the 4% transfer tax; that flag is applied by the optimizer.
 */
@Component
public class FalusiCsokCalculator implements LoanTypeCalculator {

    private static final BigDecimal GRANT_1 = new BigDecimal("1000000");
    private static final BigDecimal GRANT_2 = new BigDecimal("4000000");
    private static final BigDecimal GRANT_3 = new BigDecimal("15000000");

    @Override
    public LoanType getSupportedType() {
        return LoanType.FALUSI_CSOK;
    }

    @Override
    public LoanComponentResult calculate(LoanComponentRequest comp) {
        int children = orElse(comp.childrenExisting(), 0) + orElse(comp.childrenUndertaken(), 0);
        BigDecimal cap = grantFor(children);
        BigDecimal amount = cap(orElse(comp.requestedAmount(), cap), cap);

        return LoanComponentResult.builder()
                .loanType(LoanType.FALUSI_CSOK)
                .loanTypeName(LoanType.FALUSI_CSOK.displayName)
                .approvedAmount(amount)
                .interestRatePercent(BigDecimal.ZERO)
                .termYears(0)
                .termMonths(0)
                .typeMaxAmount(cap)
                .amountCapped(orElse(comp.requestedAmount(), cap).compareTo(cap) > 0)
                .monthlyPaymentBase(BigDecimal.ZERO)
                .totalRepaymentBase(BigDecimal.ZERO)
                .monthlyPaymentYear1(BigDecimal.ZERO)
                .monthlyPaymentFromYear2(BigDecimal.ZERO)
                .events(List.of())
                .totalForgiven(amount)
                .totalPausedMonths(0)
                .effectivePrincipal(BigDecimal.ZERO)
                .effectiveTotalRepayment(BigDecimal.ZERO)
                .typeNotes("Vissza nem térítendő Falusi CSOK támogatás preferált kistelepülésen. "
                        + "1 gyermek: 1 M Ft, 2 gyermek: 4 M Ft, 3 vagy több: 15 M Ft. "
                        + "4% illetékmentesség. Nem kombinálható Wekerle Plusszal.")
                .build();
    }

    private BigDecimal grantFor(int children) {
        if (children >= 3) return GRANT_3;
        if (children == 2) return GRANT_2;
        if (children == 1) return GRANT_1;
        return BigDecimal.ZERO;
    }
}

package dev.attilatorok.radar.loan.calculator;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.dto.LoanEvent;
import dev.attilatorok.radar.loan.entity.LoanType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Calculator for <b>CSOK Plusz</b> (2026 rules).
 *
 * <h2>Key parameters</h2>
 * <ul>
 *   <li>Interest: <b>3 %</b> fixed (max).</li>
 *   <li>Term: <b>10–25 years</b>.</li>
 *   <li>Maximum amount based on total children (existing + undertaken):
 *       <ul>
 *         <li>1 child  → 15 000 000 HUF</li>
 *         <li>2 children → 30 000 000 HUF</li>
 *         <li>3+ children → 50 000 000 HUF</li>
 *       </ul>
 *   </li>
 *   <li>Year 1 (months 1–12): <b>interest-only</b> payments.</li>
 *   <li>From month 13: standard annuity on the full principal.</li>
 * </ul>
 *
 * <h2>Child-birth events (children born <em>after</em> the loan application)</h2>
 * <ul>
 *   <li><b>1st new child</b>: <b>12-month moratorium</b> (interest + principal paused).</li>
 *   <li><b>2nd new child</b>: <b>10 000 000 HUF</b> principal forgiven.</li>
 *   <li><b>3rd new child</b>: additional <b>10 000 000 HUF</b> principal forgiven.</li>
 * </ul>
 */
@Component
public class CsokPluszCalculator implements LoanTypeCalculator {

    private static final BigDecimal RATE          = new BigDecimal("3");
    private static final BigDecimal FORGIVE_PER_CHILD = new BigDecimal("10000000");
    private static final int MIN_TERM_YEARS       = 10;
    private static final int MAX_TERM_YEARS       = 25;

    // Child-count-based max amounts
    private static final BigDecimal MAX_1_CHILD   = new BigDecimal("15000000");
    private static final BigDecimal MAX_2_CHILDREN = new BigDecimal("30000000");
    private static final BigDecimal MAX_3_CHILDREN = new BigDecimal("50000000");

    @Override
    public LoanType getSupportedType() {
        return LoanType.CSOK_PLUSZ;
    }

    @Override
    public LoanComponentResult calculate(LoanComponentRequest comp) {
        // ── Total children determines the loan cap ────────────────────────────
        int totalChildren = orElse(comp.childrenExisting(), 0)
                          + orElse(comp.childrenUndertaken(), 0);
        BigDecimal typeMax = maxAmountForChildren(totalChildren);

        // ── Effective parameters ──────────────────────────────────────────────
        BigDecimal principal  = cap(orElse(comp.requestedAmount(), typeMax), typeMax);
        int        termYears  = cap(
                Math.max(orElse(comp.termYears(), MAX_TERM_YEARS), MIN_TERM_YEARS),
                MAX_TERM_YEARS);
        int        termMonths   = termYears * 12;
        int        childrenBorn = orElse(comp.childrenBorn(), 0); // born AFTER application

        // ── Payment schedule ──────────────────────────────────────────────────
        // Year 1 (months 1–12): interest-only
        BigDecimal monthlyYear1 = principal
                .multiply(RATE.divide(BD100, 10, RoundingMode.HALF_UP))
                .divide(BigDecimal.valueOf(12), 0, RoundingMode.HALF_UP);

        // Month 13+: annuity on full principal over remaining months
        int remainingMonths = termMonths - 12;
        BigDecimal monthlyYear2 = (remainingMonths > 0)
                ? annuity(principal, RATE, remainingMonths)
                : BigDecimal.ZERO;

        BigDecimal totalBase = monthlyYear1.multiply(BigDecimal.valueOf(12))
                .add(monthlyYear2.multiply(BigDecimal.valueOf(remainingMonths)));

        // ── Events ────────────────────────────────────────────────────────────
        List<LoanEvent> events        = new ArrayList<>();
        BigDecimal      totalForgiven = BigDecimal.ZERO;
        int             totalPaused   = 0;

        if (childrenBorn >= 1) {
            events.add(new LoanEvent(
                    "1. gyermek születésekor (kérelem után): 12 hónapos fizetési moratórium",
                    BigDecimal.ZERO, 12));
            totalPaused += 12;
        }
        if (childrenBorn >= 2) {
            BigDecimal forgiven = FORGIVE_PER_CHILD.min(principal);
            events.add(new LoanEvent(
                    "2. gyermek születésekor: 10 000 000 HUF tőkeelengedés",
                    forgiven, 0));
            totalForgiven = forgiven;
        }
        if (childrenBorn >= 3) {
            BigDecimal remaining      = principal.subtract(totalForgiven).max(BigDecimal.ZERO);
            BigDecimal forgiven3      = FORGIVE_PER_CHILD.min(remaining);
            events.add(new LoanEvent(
                    "3. gyermek születésekor: további 10 000 000 HUF tőkeelengedés",
                    forgiven3, 0));
            totalForgiven = totalForgiven.add(forgiven3);
        }

        BigDecimal effectivePrincipal = principal.subtract(totalForgiven).max(BigDecimal.ZERO);
        BigDecimal effYear2           = (remainingMonths > 0)
                ? annuity(effectivePrincipal, RATE, remainingMonths)
                : BigDecimal.ZERO;
        BigDecimal effectiveTotal     = monthlyYear1.multiply(BigDecimal.valueOf(12))
                .add(effYear2.multiply(BigDecimal.valueOf(remainingMonths)));

        return LoanComponentResult.builder()
                .loanType(LoanType.CSOK_PLUSZ)
                .loanTypeName(LoanType.CSOK_PLUSZ.displayName)
                .approvedAmount(principal)
                .interestRatePercent(RATE)
                .termYears(termYears)
                .termMonths(termMonths)
                .typeMaxAmount(typeMax)
                .amountCapped(orElse(comp.requestedAmount(), typeMax).compareTo(typeMax) > 0)
                .monthlyPaymentBase(monthlyYear2)       // "base" = from year 2
                .totalRepaymentBase(totalBase)
                .monthlyPaymentYear1(monthlyYear1)
                .monthlyPaymentFromYear2(monthlyYear2)
                .events(events)
                .totalForgiven(totalForgiven)
                .totalPausedMonths(totalPaused)
                .effectivePrincipal(effectivePrincipal)
                .effectiveTotalRepayment(effectiveTotal)
                .typeNotes(String.format(
                        "3%% fix kamat, 10–25 év futamidő. "
                        + "Meglévő + vállalt gyermek alapján max összeg: %,.0f HUF. "
                        + "1. év: csak kamatot fizet; 13. hónaptól annuitás. "
                        + "Gyermek születésekor moratórium és/vagy tőkeelengedés.",
                        typeMax.doubleValue()))
                .build();
    }

    private BigDecimal maxAmountForChildren(int totalChildren) {
        if (totalChildren >= 3) return MAX_3_CHILDREN;
        if (totalChildren == 2) return MAX_2_CHILDREN;
        return MAX_1_CHILD; // 1 or 0 (treat 0 as 1 to prevent division edge cases)
    }
}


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
 * Calculator for <b>Babaváró Hitel</b> (2026 rules).
 *
 * <h2>Key parameters</h2>
 * <ul>
 *   <li>Interest: <b>0 %</b> for the first five years when a child is born in time.</li>
 *   <li>State guarantee fee: <b>0.5 % / year</b> on the remaining principal.</li>
 *   <li>Maximum amount: <b>11 000 000 HUF</b>. Term: <b>5–20 years</b>.</li>
 * </ul>
 *
 * <h2>Child-birth events</h2>
 * <ul>
 *   <li><b>1st child</b> (born within 5 years): interest remains 0 %;
 *       payments paused for <b>36 months</b>.</li>
 *   <li><b>2nd child</b>: <b>30 %</b> of the remaining principal forgiven;
 *       payments paused for <b>36 months</b>.</li>
 *   <li><b>3rd child</b>: <b>100 %</b> of the remaining principal forgiven (loan closed).</li>
 * </ul>
 *
 * <h2>Penalty (no child born within 5 years)</h2>
 * <p>Model this by leaving {@code childrenBorn = 0} and supplying a non-null
 * {@code penaltyReferenceRatePercent} (defaults to 12 % if null).
 * The calculator estimates the accumulated subsidy that must be repaid in a lump sum
 * and notes that the remaining balance converts to a market-rate loan.</p>
 */
@Component
public class BabaVaroCalculator implements LoanTypeCalculator {

    private static final BigDecimal MAX_AMOUNT          = new BigDecimal("11000000");
    private static final BigDecimal DEFAULT_PENALTY_RATE = new BigDecimal("12");
    private static final BigDecimal RATE_30_PCT          = new BigDecimal("0.30");
    private static final BigDecimal GUARANTEE_ANNUAL    = new BigDecimal("0.005");
    private static final int        MIN_TERM_YEARS       = 5;
    private static final int        MAX_TERM_YEARS       = 20;

    @Override
    public LoanType getSupportedType() {
        return LoanType.BABAVARO;
    }

    @Override
    public LoanComponentResult calculate(LoanComponentRequest comp) {
        // ── Effective parameters ──────────────────────────────────────────────
        BigDecimal principal    = cap(orElse(comp.requestedAmount(), MAX_AMOUNT), MAX_AMOUNT);
        int        termYears    = Math.max(MIN_TERM_YEARS,
                cap(orElse(comp.termYears(), MAX_TERM_YEARS), MAX_TERM_YEARS));
        int        termMonths   = termYears * 12;
        int        childrenBorn = orElse(comp.childrenBorn(), 0);
        boolean    penaltyMode  = (childrenBorn == 0 && comp.penaltyReferenceRatePercent() != null);

        // Equal principal instalments, plus 0.5%/year guarantee fee on the balance.
        BigDecimal instalment = principal.divide(BigDecimal.valueOf(termMonths), 0, RoundingMode.HALF_UP);
        BigDecimal monthlyFeeRate = GUARANTEE_ANNUAL.divide(BigDecimal.valueOf(12), 10, RoundingMode.HALF_UP);
        BigDecimal balance = principal;
        BigDecimal totalFee = BigDecimal.ZERO;
        BigDecimal feeAtStart = BigDecimal.ZERO;
        BigDecimal feeAfterYear1 = BigDecimal.ZERO;
        for (int month = 0; month < termMonths; month++) {
            BigDecimal fee = balance.multiply(monthlyFeeRate).setScale(0, RoundingMode.HALF_UP);
            if (month == 0) feeAtStart = fee;
            if (month == Math.min(12, termMonths - 1)) feeAfterYear1 = fee;
            totalFee = totalFee.add(fee);
            balance = balance.subtract(instalment).max(BigDecimal.ZERO);
        }
        BigDecimal monthlyYear1 = instalment.add(feeAtStart);
        BigDecimal monthlyYear2 = instalment.add(feeAfterYear1);
        BigDecimal totalBase = principal.add(totalFee);

        // ── Events ────────────────────────────────────────────────────────────
        List<LoanEvent> events       = new ArrayList<>();
        BigDecimal      totalForgiven = BigDecimal.ZERO;
        int             totalPaused  = 0;

        if (!penaltyMode) {
            if (childrenBorn >= 1) {
                events.add(new LoanEvent(
                        "1. gyermek születésekor: 36 hónapos fizetési szünet (0% kamat megmarad)",
                        BigDecimal.ZERO, 36));
                totalPaused += 36;
            }
            if (childrenBorn >= 2) {
                BigDecimal forgiven = principal.multiply(RATE_30_PCT).setScale(0, RoundingMode.HALF_UP);
                events.add(new LoanEvent(
                        "2. gyermek születésekor: tőke 30%-a elengedve + 36 hónapos szünet",
                        forgiven, 36));
                totalForgiven = forgiven;
                totalPaused  += 36;
            }
            if (childrenBorn >= 3) {
                BigDecimal remaining = principal.subtract(totalForgiven).max(BigDecimal.ZERO);
                events.add(new LoanEvent(
                        "3. gyermek születésekor: teljes fennmaradó tőke elengedve – hitel lezárva",
                        remaining, 0));
                totalForgiven = totalForgiven.add(remaining);
            }
        } else {
            // Penalty: approximate accumulated subsidy = P × rate × 5 years
            BigDecimal penaltyRate = orElse(comp.penaltyReferenceRatePercent(), DEFAULT_PENALTY_RATE);
            BigDecimal accSubsidy  = principal
                    .multiply(penaltyRate.divide(BD100, 10, RoundingMode.HALF_UP))
                    .multiply(BigDecimal.valueOf(5))
                    .setScale(0, RoundingMode.HALF_UP);
            events.add(new LoanEvent(
                    String.format("5 éven belül nem született gyermek: ~%,.0f HUF szubvenciót vissza "
                            + "kell fizetni egyszerre, fennmaradó tőke piaci kamatra (%.1f%%) vált",
                            accSubsidy.doubleValue(), penaltyRate.doubleValue()),
                    BigDecimal.ZERO, 0));
        }

        BigDecimal effectivePrincipal = principal.subtract(totalForgiven).max(BigDecimal.ZERO);
        BigDecimal feeOnEffective = principal.signum() == 0
                ? BigDecimal.ZERO
                : totalFee.multiply(effectivePrincipal).divide(principal, 0, RoundingMode.HALF_UP);
        BigDecimal effectiveTotal = effectivePrincipal.add(feeOnEffective);

        return LoanComponentResult.builder()
                .loanType(LoanType.BABAVARO)
                .loanTypeName(LoanType.BABAVARO.displayName)
                .approvedAmount(principal)
                .interestRatePercent(BigDecimal.ZERO)
                .termYears(termYears)
                .termMonths(termMonths)
                .typeMaxAmount(MAX_AMOUNT)
                .amountCapped(orElse(comp.requestedAmount(), MAX_AMOUNT).compareTo(MAX_AMOUNT) > 0)
                .monthlyPaymentBase(monthlyYear2)
                .totalRepaymentBase(totalBase)
                .monthlyPaymentYear1(monthlyYear1)
                .monthlyPaymentFromYear2(monthlyYear2)
                .events(events)
                .totalForgiven(totalForgiven)
                .totalPausedMonths(totalPaused)
                .effectivePrincipal(effectivePrincipal)
                .effectiveTotalRepayment(effectiveTotal)
                .typeNotes("0% kamat az első 5 évben, plusz évi 0,5% kezességvállalási díj a fennálló tőkére. "
                        + "Max összeg: 11 000 000 HUF, futamidő: 5–20 év. "
                        + "A hitel 75%-a önerőként beszámítható, ha a folyósítás a jelzálogkérelmet megelőző 90 napon belül történik. "
                        + "Gyermek születésekor fizetési szünet és/vagy tőkeelengedés.")
                .build();
    }
}


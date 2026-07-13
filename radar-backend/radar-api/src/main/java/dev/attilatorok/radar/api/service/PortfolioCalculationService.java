package dev.attilatorok.radar.api.service;

import dev.attilatorok.radar.api.dto.*;
import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.entity.LoanType;
import dev.attilatorok.radar.loan.service.LoanCalculatorService;
import dev.attilatorok.radar.savings.dto.SavingsProjectionRequest;
import dev.attilatorok.radar.savings.dto.SavingsProjectionResult;
import dev.attilatorok.radar.savings.service.SavingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Orchestrates the full property-purchase affordability calculation:
 *
 * <ol>
 *   <li>Project liquid savings at the target date.</li>
 *   <li>Apply the selected loan types in fixed priority order
 *       (Babaváró → CSOK Plusz → OtthonStart → Piaci), each covering as much
 *       of the remaining property-price gap as possible.</li>
 *   <li>Sum monthly payments, total repayment, and child-forgiveness bonuses.</li>
 *   <li>Optionally deduct the employer housing bonus (1 M HUF / year).</li>
 *   <li>Run the JTM / DSTI affordability check.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PortfolioCalculationService {

    private final SavingsService        savingsService;
    private final LoanCalculatorService loanService;

    /** Fixed priority order – subsidised loans first, market last. */
    private static final List<LoanType> LOAN_PRIORITY =
            List.of(LoanType.BABAVARO, LoanType.CSOK_PLUSZ, LoanType.OTTHON_START, LoanType.PIACI);

    private static final BigDecimal EMPLOYER_BONUS_PER_YEAR = new BigDecimal("1000000");
    private static final BigDecimal MONTHS_IN_YEAR          = BigDecimal.valueOf(12);

    /** Standard property transfer duty rate (vagyonszerzési illeték). */
    private static final BigDecimal TRANSFER_TAX_RATE = new BigDecimal("0.04");

    // ─────────────────────────────────────────────────────────────────────────

    public PropertyLoanResult calculate(PropertyLoanRequest request) {

        // ── 1. Project savings ────────────────────────────────────────────────
        SavingsProjectionResult savings = savingsService.projectSavings(
                new SavingsProjectionRequest(
                        request.targetYearMonth(),
                        request.includeBondInterest(),
                        request.ignoreBondFees()));

        BigDecimal ownContrib    = savings.totalAvailable();

        // ── Transfer tax (vagyonszerzési illeték) ────────────────────────────────
        // CSOK Plusz grants a full waiver; otherwise the standard 4 % applies.
        boolean csokPluszSelected = request.loans() != null &&
                request.loans().stream().anyMatch(cfg -> cfg.loanType() == LoanType.CSOK_PLUSZ);
        BigDecimal transferTax = csokPluszSelected
                ? BigDecimal.ZERO
                : request.propertyPrice().multiply(TRANSFER_TAX_RATE).setScale(0, RoundingMode.HALF_UP);

        // Total amount that needs to be funded = property price + transfer tax
        BigDecimal totalNeeded   = request.propertyPrice().add(transferTax);
        BigDecimal remainingGap  = totalNeeded.subtract(ownContrib).max(BigDecimal.ZERO);

        // ── 2. Build config map (type → request config) ───────────────────────
        Map<LoanType, LoanTypeConfig> configByType = new LinkedHashMap<>();
        if (request.loans() != null) {
            for (LoanTypeConfig cfg : request.loans()) {
                configByType.put(cfg.loanType(), cfg);
            }
        }

        // ── 3. Apply loans in priority order ──────────────────────────────────
        List<LoanBreakdownItem> loanItems       = new ArrayList<>();
        BigDecimal totalLoanAmount              = BigDecimal.ZERO;
        BigDecimal totalMonthly                 = BigDecimal.ZERO;
        BigDecimal totalMonthlyYear1            = BigDecimal.ZERO;
        BigDecimal totalRepayment               = BigDecimal.ZERO;
        BigDecimal totalForgiven                = BigDecimal.ZERO;
        int        maxTermYears                 = 1;

        for (LoanType type : LOAN_PRIORITY) {
            if (!configByType.containsKey(type)) continue;
            if (remainingGap.compareTo(BigDecimal.ZERO) <= 0) break;

            LoanTypeConfig cfg = configByType.get(type);

            // Amount = min(remaining gap, user-requested, statutory max)
            BigDecimal amount = remainingGap;
            if (type.maxAmount != null)         amount = amount.min(type.maxAmount);
            // For CSOK Plusz, the actual cap is child-count-based – the calculator will enforce it.
            // We pass the remaining gap and let the calculator cap it.

            LoanComponentRequest comp = new LoanComponentRequest(
                    type,
                    amount,
                    cfg.termYears(),
                    cfg.interestRatePercent(),
                    cfg.childrenExisting(),
                    cfg.childrenUndertaken(),
                    cfg.childrenBorn(),
                    null /* penaltyReferenceRatePercent – not used here */);

            LoanComponentResult result = loanService.calculateComponent(comp);

            loanItems.add(new LoanBreakdownItem(
                    type,
                    result.getLoanTypeName(),
                    result.getApprovedAmount(),
                    result.getInterestRatePercent(),
                    result.getTermYears(),
                    result.getMonthlyPaymentFromYear2(),
                    result.getMonthlyPaymentYear1(),
                    result.getTotalRepaymentBase(),
                    result.getTotalForgiven(),
                    result.getEffectiveTotalRepayment(),
                    result.getEvents()));

            totalLoanAmount   = totalLoanAmount.add(result.getApprovedAmount());
            totalMonthly      = totalMonthly.add(result.getMonthlyPaymentFromYear2());
            totalMonthlyYear1 = totalMonthlyYear1.add(result.getMonthlyPaymentYear1());
            totalRepayment    = totalRepayment.add(result.getTotalRepaymentBase());
            totalForgiven     = totalForgiven.add(result.getTotalForgiven());
            remainingGap      = remainingGap.subtract(result.getApprovedAmount()).max(BigDecimal.ZERO);
            if (result.getTermYears() > maxTermYears) maxTermYears = result.getTermYears();
        }

        BigDecimal fundingGap            = totalNeeded.subtract(ownContrib).subtract(totalLoanAmount).max(BigDecimal.ZERO);
        BigDecimal effectiveTotalRepayment = totalRepayment.subtract(totalForgiven).max(BigDecimal.ZERO);

        // ── 4. Employer bonus ─────────────────────────────────────────────────
        BigDecimal bonusMonthly = BigDecimal.ZERO;
        BigDecimal bonusTotal   = BigDecimal.ZERO;
        if (request.applyEmployerBonus() && !loanItems.isEmpty()) {
            bonusMonthly = EMPLOYER_BONUS_PER_YEAR.divide(MONTHS_IN_YEAR, 0, RoundingMode.HALF_UP);
            bonusTotal   = EMPLOYER_BONUS_PER_YEAR.multiply(BigDecimal.valueOf(maxTermYears));
        }

        BigDecimal adjustedMonthly = totalMonthly.subtract(bonusMonthly).max(BigDecimal.ZERO);
        BigDecimal adjustedTotal   = effectiveTotalRepayment.subtract(bonusTotal).max(BigDecimal.ZERO);

        // ── 5. JTM / DSTI check ───────────────────────────────────────────────
        BigDecimal income   = request.netMonthlyIncome();
        BigDecimal jtmLimit = null;
        String     jtmNote;
        if (income == null || income.signum() <= 0) {
            jtmNote = "Nettó havi jövedelem nem adott meg – JTM ellenőrzés nem lehetséges.";
        } else {
            boolean    highIncome = income.compareTo(new BigDecimal("800000")) >= 0;
            BigDecimal rate       = highIncome ? new BigDecimal("0.60") : new BigDecimal("0.50");
            jtmLimit = income.multiply(rate).setScale(0, RoundingMode.HALF_UP);
            jtmNote  = String.format(
                    "Nettó jövedelem: %,.0f HUF → JTM-korlát: %s → max havi törlesztő: %,.0f HUF",
                    income.doubleValue(), highIncome ? "60%" : "50%", jtmLimit.doubleValue());
        }
        boolean jtmExceeded = jtmLimit != null && adjustedMonthly.compareTo(jtmLimit) > 0;

        return new PropertyLoanResult(
                savings,
                request.propertyPrice(),
                ownContrib,
                loanItems,
                transferTax,
                fundingGap,
                totalLoanAmount,
                totalMonthly,
                totalMonthlyYear1,
                totalRepayment,
                totalForgiven,
                effectiveTotalRepayment,
                request.applyEmployerBonus(),
                bonusMonthly,
                bonusTotal,
                adjustedMonthly,
                adjustedTotal,
                jtmLimit,
                jtmExceeded,
                jtmNote);
    }
}


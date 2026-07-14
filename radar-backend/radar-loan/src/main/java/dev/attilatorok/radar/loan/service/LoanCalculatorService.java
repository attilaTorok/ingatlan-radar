package dev.attilatorok.radar.loan.service;

import dev.attilatorok.radar.loan.calculator.LoanTypeCalculator;
import dev.attilatorok.radar.loan.dto.*;
import dev.attilatorok.radar.loan.entity.LoanType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Stateless loan calculation service.
 *
 * <p>Nothing is persisted. Call {@link #calculate(LoanScenarioRequest)} to get a
 * full result and discard it when done – no save, no load, no delete.</p>
 *
 * <p>The loan type rules (rates, caps, child-birth events) live entirely in the
 * {@link LoanType} enum and the {@link LoanTypeCalculator} implementations.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoanCalculatorService {

    private final List<LoanTypeCalculator> calculators; // all @Component calculators injected by Spring

    private Map<LoanType, LoanTypeCalculator> calcMap; // lazily initialised lookup

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Returns metadata for every available loan type.
     * The UI uses this list to build the loan-selection panel.
     */
    public List<LoanTypeInfo> getLoanTypes() {
        return Arrays.stream(LoanType.values())
                .map(this::toTypeInfo)
                .toList();
    }

    /**
     * Calculates a single loan component in isolation.
     * Used by the portfolio calculation service to apply loans one by one.
     */
    public LoanComponentResult calculateComponent(LoanComponentRequest comp) {
        return calculatorFor(comp.loanType()).calculate(comp);
    }

    /**
     * Calculates a full loan scenario from the request.
     * The result is transient – call this as often as needed, nothing is stored.
     */
    public LoanScenarioResult calculate(LoanScenarioRequest request) {
        List<LoanComponentResult> componentResults = request.components() == null
                ? List.of()
                : request.components().stream()
                        .map(c -> calculatorFor(c.loanType()).calculate(c))
                        .toList();

        // ── Aggregates ────────────────────────────────────────────────────────
        BigDecimal totalLoan         = sum(componentResults, LoanComponentResult::getApprovedAmount);
        BigDecimal totalMonthly      = sum(componentResults, LoanComponentResult::getMonthlyPaymentFromYear2);
        BigDecimal totalMonthlyYear1 = sum(componentResults, LoanComponentResult::getMonthlyPaymentYear1);
        BigDecimal totalEffective    = sum(componentResults, LoanComponentResult::getEffectiveTotalRepayment);
        BigDecimal totalForgiven     = sum(componentResults, LoanComponentResult::getTotalForgiven);

        BigDecimal ownContrib  = orZero(request.ownContribution());
        BigDecimal fundingGap  = request.propertyPrice()
                .subtract(ownContrib)
                .subtract(totalLoan);

        // ── JTM / DSTI affordability check ───────────────────────────────────
        BigDecimal income = request.netMonthlyIncome();
        BigDecimal jtmLimit;
        String     jtmNote;
        if (income == null || income.signum() <= 0) {
            jtmLimit = null;
            jtmNote  = "Nettó havi jövedelem nem adott meg – JTM ellenőrzés nem lehetséges.";
        } else {
            boolean    highIncome = income.compareTo(new BigDecimal("800000")) >= 0;
            BigDecimal rate       = highIncome ? new BigDecimal("0.60") : new BigDecimal("0.50");
            jtmLimit = income.multiply(rate).setScale(0, RoundingMode.HALF_UP);
            jtmNote  = String.format(
                    "Nettó jövedelem: %,.0f HUF → JTM-korlát: %s → max havi törlesztő: %,.0f HUF",
                    income.doubleValue(), highIncome ? "60%" : "50%", jtmLimit.doubleValue());
        }
        boolean jtmExceeded = jtmLimit != null && totalMonthly.compareTo(jtmLimit) > 0;

        // ── Renovation / acquisition cost breakdown ───────────────────────────
        BigDecimal renovationCosts;
        BigDecimal transferTax;
        BigDecimal totalAcquisitionCost;
        if (request.includeRenovationCosts()) {
            renovationCosts      = request.propertyPrice()
                    .multiply(new BigDecimal("0.10"))
                    .setScale(0, RoundingMode.HALF_UP);
            transferTax          = request.propertyPrice()
                    .multiply(new BigDecimal("0.04"))
                    .setScale(0, RoundingMode.HALF_UP);
            totalAcquisitionCost = request.propertyPrice()
                    .add(renovationCosts)
                    .add(transferTax);
        } else {
            renovationCosts      = null;
            transferTax          = null;
            totalAcquisitionCost = request.propertyPrice();
        }

        return new LoanScenarioResult(
                null,   // no persisted id
                request.name(),
                request.propertyPrice(),
                ownContrib,
                income,
                componentResults,
                totalLoan,
                totalMonthly,
                totalMonthlyYear1,
                totalEffective,
                totalForgiven,
                fundingGap,
                jtmLimit,
                jtmExceeded,
                jtmNote,
                renovationCosts,
                transferTax,
                totalAcquisitionCost);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private LoanTypeCalculator calculatorFor(LoanType type) {
        if (calcMap == null) {
            calcMap = calculators.stream()
                    .collect(Collectors.toMap(LoanTypeCalculator::getSupportedType, Function.identity()));
        }
        LoanTypeCalculator calc = calcMap.get(type);
        if (calc == null) {
            throw new IllegalArgumentException("No calculator registered for loan type: " + type);
        }
        return calc;
    }

    private LoanTypeInfo toTypeInfo(LoanType t) {
        boolean hasChildEvents = t == LoanType.BABAVARO || t == LoanType.CSOK_PLUSZ;
        String notes = switch (t) {
            case BABAVARO     -> "0% kamat, max 11 M HUF, max 20 év. Gyermek születésekor szünet/elengedés.";
            case CSOK_PLUSZ   -> "3% kamat, 10–25 év. Max 15/30/50 M HUF (gyermekszám alapján). "
                                 + "1. év csak kamat. Gyermek születésekor moratórium/elengedés.";
            case OTTHON_START -> "3% kamat, max 50 M HUF, max 25 év. Első lakásvásárlóknak. "
                                 + "Min. önerő: 10%.";
            case PIACI        -> "Piaci kamat (2026: ~6,5–7,5%). Nincs törvényi összeghatár. "
                                 + "Min. önerő: 20%.";
        };
        return new LoanTypeInfo(
                t.name(),
                t.displayName,
                t.fixedInterestRatePercent,
                t.maxAmount,
                t.maxTermYears,
                t.requiresUserRate(),
                hasChildEvents,
                notes);
    }

    private BigDecimal sum(List<LoanComponentResult> list,
                           java.util.function.Function<LoanComponentResult, BigDecimal> extractor) {
        return list.stream()
                .map(extractor)
                .filter(v -> v != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal orZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}

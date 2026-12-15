package dev.attilatorok.radar.loan.service;

import dev.attilatorok.radar.loan.calculator.LoanTypeCalculator;
import dev.attilatorok.radar.loan.dto.*;
import dev.attilatorok.radar.loan.entity.LoanType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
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
     *
     * <p>When {@code propertyPrice} and {@code ownContribution} are both provided the
     * calculator applies an <em>auto-allocation</em> rule: each loan component whose
     * {@code requestedAmount} is {@code null} (meaning "use the maximum") is capped to
     * the remaining funding gap so that the combined loan total never exceeds what is
     * actually needed.  Components with an explicit {@code requestedAmount} are used
     * as-is (still subject to the statutory maximum inside the individual calculators).</p>
     */
    public LoanScenarioResult calculate(LoanScenarioRequest request) {

        // ── Determine initial funding gap for auto-allocation ─────────────────
        // When renovation costs are included the true requirement is larger than
        // just the property price (+ 15 % renovation reserve + 4 % transfer tax).
        BigDecimal acquisitionCost;
        if (request.includeRenovationCosts() && request.propertyPrice() != null) {
            BigDecimal reno = request.propertyPrice()
                    .multiply(new BigDecimal("0.15")).setScale(0, RoundingMode.HALF_UP);
            BigDecimal tax  = request.propertyPrice()
                    .multiply(new BigDecimal("0.04")).setScale(0, RoundingMode.HALF_UP);
            acquisitionCost = request.propertyPrice().add(reno).add(tax);
        } else {
            acquisitionCost = request.propertyPrice();
        }

        // loanGap = null means "no context → no capping"
        BigDecimal loanGap = (acquisitionCost != null && request.ownContribution() != null)
                ? acquisitionCost.subtract(orZero(request.ownContribution())).max(BigDecimal.ZERO)
                : (acquisitionCost != null ? acquisitionCost : null);

        // ── Calculate each loan component ─────────────────────────────────────
        List<LoanComponentResult> componentResults = new ArrayList<>();
        if (request.components() != null) {
            for (LoanComponentRequest c : request.components()) {
                // If the gap is already zero, adding more loans makes no sense
                if (loanGap != null && loanGap.compareTo(BigDecimal.ZERO) <= 0) break;

                // Auto-cap: only when no explicit amount was requested
                LoanComponentRequest effective = c;
                if (loanGap != null && c.requestedAmount() == null) {
                    effective = new LoanComponentRequest(
                            c.loanType(), loanGap, c.termYears(), c.interestRatePercent(),
                            c.childrenExisting(), c.childrenUndertaken(), c.childrenBorn(),
                            c.penaltyReferenceRatePercent());
                }
                effective = applyWekerleRate(effective, request.newlyBuilt());

                LoanComponentResult result = calculatorFor(effective.loanType()).calculate(effective);
                componentResults.add(result);

                if (loanGap != null) {
                    loanGap = loanGap.subtract(result.getApprovedAmount()).max(BigDecimal.ZERO);
                }
            }
        }

        // ── Aggregates ────────────────────────────────────────────────────────
        BigDecimal totalLoan         = sum(componentResults, LoanComponentResult::getApprovedAmount);
        BigDecimal totalMonthly      = sum(componentResults, LoanComponentResult::getMonthlyPaymentFromYear2);
        BigDecimal totalMonthlyYear1 = sum(componentResults, LoanComponentResult::getMonthlyPaymentYear1);
        BigDecimal totalEffective    = sum(componentResults, LoanComponentResult::getEffectiveTotalRepayment);
        BigDecimal totalForgiven     = sum(componentResults, LoanComponentResult::getTotalForgiven);

        BigDecimal ownContrib  = orZero(request.ownContribution());
        // Funding gap is relative to the *total acquisition cost* (includes renovation +
        // transfer tax when the flag is on), so the user sees the true cash shortfall.
        BigDecimal baseForGap  = acquisitionCost != null ? acquisitionCost : orZero(request.propertyPrice());
        BigDecimal fundingGap  = baseForGap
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
        if (request.includeRenovationCosts() && request.propertyPrice() != null) {
            renovationCosts      = request.propertyPrice()
                    .multiply(new BigDecimal("0.15")).setScale(0, RoundingMode.HALF_UP);
            transferTax          = request.propertyPrice()
                    .multiply(new BigDecimal("0.04")).setScale(0, RoundingMode.HALF_UP);
            totalAcquisitionCost = acquisitionCost;  // already computed above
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

    /**
     * Wekerle+ is 3 % for a new build and 5 % otherwise.
     * No construction year is stored on listings, so the caller must opt in with {@code newlyBuilt}.
     */
    private LoanComponentRequest applyWekerleRate(LoanComponentRequest c, boolean newlyBuilt) {
        if (c.loanType() != LoanType.WEKERLE_PLUSZ) return c;
        BigDecimal rate = newlyBuilt ? new BigDecimal("3") : new BigDecimal("5");
        return new LoanComponentRequest(
                c.loanType(), c.requestedAmount(), c.termYears(), rate,
                c.childrenExisting(), c.childrenUndertaken(), c.childrenBorn(),
                c.penaltyReferenceRatePercent());
    }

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
        boolean hasChildEvents = t == LoanType.BABAVARO || t == LoanType.CSOK_PLUSZ
                || t == LoanType.FALUSI_CSOK || t == LoanType.FALUSI_CSOK_HITEL;
        String notes = switch (t) {
            case BABAVARO -> "0% kamat + évi 0,5% kezességvállalási díj. Max 11 M HUF, 5–20 év. "
                    + "Házaspároknak, a fiatalabb fél 35 év alatt. A tőke 75%-a önerőként beszámítható.";
            case CSOK_PLUSZ -> "3% kamat, 10–25 év. Max 15/30/50 M HUF a gyermekszám alapján. "
                    + "1. év csak kamat. 2. és 3. gyermeknél 10-10 M Ft tőkeelengedés. 4% illetékmentesség.";
            case WEKERLE_PLUSZ -> "Wekerle Plusz. Használt ingatlan: 5%, új építésű: 3%. "
                    + "Max 50 M HUF, max 25 év. Házasság nem kell. Mindkét fél 18–45 év. "
                    + "Nem kombinálható CSOK Plusszal vagy Falusi CSOK-kal.";
            case FALUSI_CSOK -> "Vissza nem térítendő támogatás preferált kistelepülésen: "
                    + "1 / 4 / 15 M HUF. 4% illetékmentesség. Wekerle Plusszal nem kombinálható.";
            case FALUSI_CSOK_HITEL -> "3% Falusi CSOK hitel. 2 gyermek: max 10 M, 3 vagy több: max 15 M HUF.";
            case PIACI -> "Piaci kamat (2026: kb. 6,5–7,2%, A+ energetikánál −0,5 százalékpont). "
                    + "Nincs törvényi összeghatár.";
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
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal orZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}

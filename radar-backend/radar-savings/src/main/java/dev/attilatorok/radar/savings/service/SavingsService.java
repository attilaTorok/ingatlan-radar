package dev.attilatorok.radar.savings.service;

import dev.attilatorok.radar.savings.dto.*;
import dev.attilatorok.radar.savings.entity.SavingsBond;
import dev.attilatorok.radar.savings.entity.SavingsProfile;
import dev.attilatorok.radar.savings.repository.SavingsBondRepository;
import dev.attilatorok.radar.savings.repository.SavingsProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SavingsService {

    private final SavingsBondRepository    repo;
    private final SavingsProfileRepository profileRepo;

    // ── Savings Profile ──────────────────────────────────────────────────────

    /**
     * Returns the singleton savings profile.
     * Creates a blank one (all zeros) if none has been saved yet.
     */
    public SavingsProfile getProfile() {
        SavingsProfile profile = profileRepo.findById(1L).orElseGet(() -> {
            SavingsProfile blank = new SavingsProfile();
            blank.setCurrentSavings(BigDecimal.ZERO);
            blank.setMonthlyContribution(BigDecimal.ZERO);
            blank.setPartnerContribution(BigDecimal.ZERO);
            blank.setFundamentaAmount(BigDecimal.ZERO);
            return blank;
        });
        applyHouseholdDefaults(profile);
        return profile;
    }

    /** Persists (upserts) the savings profile. */
    @Transactional
    public SavingsProfile saveProfile(SavingsProfileRequest req) {
        int planned = req.plannedChildren() == null ? 0 : req.plannedChildren();
        if (planned < 0 || planned > 3) {
            throw new IllegalArgumentException("A tervezett gyermekek száma 0 és 3 között lehet.");
        }
        SavingsProfile p = getProfile();
        p.setCurrentSavings(orZero(req.currentSavings()));
        p.setMonthlyContribution(orZero(req.monthlyContribution()));
        p.setPartnerContribution(orZero(req.partnerContribution()));
        p.setFundamentaAmount(orZero(req.fundamentaAmount()));
        p.setApplicantAge(req.applicantAge() == null ? 30 : req.applicantAge());
        p.setPartnerAge(req.partnerAge() == null ? 26 : req.partnerAge());
        p.setIsMarried(Boolean.TRUE.equals(req.isMarried()));
        p.setExistingChildren(req.existingChildren() == null ? 0 : Math.max(0, req.existingChildren()));
        p.setPlannedChildren(planned);
        p.setIsFirstHome(req.isFirstHome() == null || req.isFirstHome());
        p.setNetHouseholdIncome(orZero(req.netHouseholdIncome()));
        p.setExistingMonthlyDebt(orZero(req.existingMonthlyDebt()));
        p.setUpdatedAt(java.time.LocalDateTime.now());
        return profileRepo.save(p);
    }

    /**
     * Face-value-weighted average bond rate, or 6% when no rated bonds exist.
     * Used as the default yield while savings sit invested before a purchase.
     */
    public double weightedAnnualYieldPercent() {
        BigDecimal weight = BigDecimal.ZERO;
        BigDecimal weighted = BigDecimal.ZERO;
        for (SavingsBond bond : repo.findAllByOrderByMaturityDateAsc()) {
            if (bond.getFaceValue() == null || bond.getInterestRatePercent() == null) continue;
            if (bond.getFaceValue().signum() <= 0) continue;
            weight = weight.add(bond.getFaceValue());
            weighted = weighted.add(bond.getFaceValue().multiply(bond.getInterestRatePercent()));
        }
        if (weight.signum() <= 0) return 6.0;
        return weighted.divide(weight, 4, RoundingMode.HALF_UP).doubleValue();
    }

    private void applyHouseholdDefaults(SavingsProfile p) {
        if (p.getApplicantAge() == null) p.setApplicantAge(30);
        if (p.getPartnerAge() == null) p.setPartnerAge(26);
        if (p.getIsMarried() == null) p.setIsMarried(false);
        if (p.getExistingChildren() == null) p.setExistingChildren(0);
        if (p.getPlannedChildren() == null) p.setPlannedChildren(0);
        if (p.getIsFirstHome() == null) p.setIsFirstHome(true);
        if (p.getExistingMonthlyDebt() == null) p.setExistingMonthlyDebt(BigDecimal.ZERO);
        if (p.getNetHouseholdIncome() == null) p.setNetHouseholdIncome(BigDecimal.ZERO);
    }

    // ── Savings Projection ───────────────────────────────────────────────────

    /**
     * Projects the total liquid savings available at the target date.
     *
     * <h2>Accumulation logic</h2>
     * <pre>
     *   totalAvailable =
     *       currentSavings                          (baseline, already includes bond face values)
     *     + monthlyContribution × monthsAccumulated (future salary savings, current month excluded)
     *     + partnerContribution                     (one-time)
     *     + fundamentaAmount                        (one-time)
     *     + bondInterestEarned                      (only interest, if checkbox enabled)
     *     − bondFeesDeducted                        (early-redemption fees, if checkbox disabled)
     * </pre>
     */
    public SavingsProjectionResult projectSavings(SavingsProjectionRequest req) {
        SavingsProfile profile  = getProfile();
        YearMonth      targetYM = YearMonth.parse(req.targetYearMonth());
        YearMonth      nowYM    = YearMonth.now();

        // "Exclude current month" → months between current and target, minus 1
        // e.g. July 2026 → July 2027 = 12 months difference, minus 1 = 11 accumulated months
        int months = Math.max(0, (int) ChronoUnit.MONTHS.between(nowYM, targetYM) - 1);

        BigDecimal monthlySavingsTotal = orZero(profile.getMonthlyContribution())
                .multiply(BigDecimal.valueOf(months));

        // Bond interest (only if checkbox on)
        BigDecimal bondInterest = BigDecimal.ZERO;
        BigDecimal bondFees     = BigDecimal.ZERO;

        if (req.includeBondInterest()) {
            LocalDate targetDate = targetYM.atDay(1);
            BondPortfolioResponse portfolio = getPortfolio(targetDate);
            bondInterest = portfolio.totalInterestEarned();
            if (!req.ignoreFees()) {
                bondFees = portfolio.totalEarlyRedemptionFees();
            }
        }

        BigDecimal total = orZero(profile.getCurrentSavings())
                .add(monthlySavingsTotal)
                .add(orZero(profile.getPartnerContribution()))
                .add(orZero(profile.getFundamentaAmount()))
                .add(bondInterest)
                .subtract(bondFees);

        return new SavingsProjectionResult(
                targetYM.atDay(1),
                months,
                orZero(profile.getCurrentSavings()),
                monthlySavingsTotal,
                orZero(profile.getPartnerContribution()),
                orZero(profile.getFundamentaAmount()),
                bondInterest,
                bondFees,
                total);
    }

    // ── Public API ───────────────────────────────────────────────────────────

    /**
     * Returns the full portfolio snapshot calculated for {@code queryDate}.
     * Pass {@code LocalDate.now()} to get today's values.
     */
    public BondPortfolioResponse getPortfolio(LocalDate queryDate) {
        List<BondCalculationResult> results = repo.findAllByOrderByMaturityDateAsc()
                .stream()
                .map(b -> calculateForDate(b, queryDate))
                .toList();

        BigDecimal totalInvested = sum(results, BondCalculationResult::faceValue);
        BigDecimal totalInterest = sum(results, BondCalculationResult::interestEarned);
        BigDecimal totalValue = sum(results, BondCalculationResult::currentValue);
        BigDecimal totalFees = sum(results, BondCalculationResult::earlyRedemptionFee);
        BigDecimal totalNet = sum(results, BondCalculationResult::netValueIfRedeemed);

        return new BondPortfolioResponse(
                queryDate, results,
                totalInvested, totalInterest, totalValue, totalFees, totalNet);
    }

    @Transactional
    public BondCalculationResult save(SavingsBondRequest request) {
        SavingsBond bond = mapToEntity(request);
        bond.setExpectedMaturityValue(computeExpectedMaturityValue(bond));
        SavingsBond saved = repo.save(bond);
        return calculateForDate(saved, LocalDate.now());
    }

    @Transactional
    public void delete(Long id) {
        repo.deleteById(id);
    }

    // ── Per-bond calculation ─────────────────────────────────────────────────

    public BondCalculationResult calculateForDate(SavingsBond bond, LocalDate queryDate) {
        BigDecimal interestEarned = computeAccruedInterest(bond, queryDate);
        BigDecimal currentValue = bond.getFaceValue().add(interestEarned);
        boolean inFreeWindow = isInFreeRedemptionWindow(bond, queryDate);
        BigDecimal fee = computeEarlyRedemptionFee(bond, queryDate, inFreeWindow);
        BigDecimal netValue = currentValue.subtract(fee);

        return new BondCalculationResult(
                bond.getId(),
                bond.getName(),
                bond.getBondType(),
                bond.getPurchaseDate(),
                bond.getBondStartingDate(),
                bond.getMaturityDate(),
                bond.getDurationMonths(),
                bond.getFaceValue(),
                bond.getInterestRatePercent(),
                bond.getStartingInterestRatePercent(),
                bond.getEndingInterestRatePercent(),
                bond.getInterestStepMonths(),
                bond.getEarlyRedemptionFeePercent(),
                bond.getFreeRedemptionPeriodMonths(),
                bond.getFreeRedemptionWindowDays(),
                bond.getExpectedMaturityValue(),
                bond.getNotes(),
                queryDate,
                interestEarned,
                currentValue,
                inFreeWindow,
                fee,
                netValue);
    }

    // ── Interest calculation ─────────────────────────────────────────────────

    /**
     * Calculates the interest accrued from {@code bondStartingDate} up to
     * {@code queryDate} (capped at {@code maturityDate}).
     *
     * <ul>
     *   <li>Stepped bonds (MAP_Plus, DKJ-style): each step period earns
     *       {@code faceValue × periodRate × (daysElapsed / daysInPeriod)}.
     *       Rates are linearly interpolated between
     *       {@code startingInterestRatePercent} and {@code endingInterestRatePercent}.</li>
     *   <li>Flat-rate bonds: simple interest on a 365-day year.</li>
     * </ul>
     */
    private BigDecimal computeAccruedInterest(SavingsBond bond, LocalDate queryDate) {
        LocalDate start = bond.getBondStartingDate();
        LocalDate maturity = bond.getMaturityDate();
        LocalDate effectiveEnd = queryDate.isAfter(maturity) ? maturity : queryDate;

        if (!effectiveEnd.isAfter(start)) return BigDecimal.ZERO;

        if (isSteppedBond(bond)) {
            return computeSteppedInterest(bond, start, effectiveEnd);
        } else {
            return computeFlatInterest(bond, start, effectiveEnd);
        }
    }

    private boolean isSteppedBond(SavingsBond bond) {
        return bond.getStartingInterestRatePercent() != null
                && bond.getEndingInterestRatePercent() != null
                && bond.getInterestStepMonths() != null;
    }

    /**
     * Stepped-rate interest: iterate over each step window, applying the
     * linearly-stepped annual rate for the fraction of that window that falls
     * before {@code effectiveEnd}.
     */
    private BigDecimal computeSteppedInterest(SavingsBond bond,
                                              LocalDate accrualStart,
                                              LocalDate effectiveEnd) {
        List<BigDecimal> rates = buildStepRates(bond);
        int stepMonths = bond.getInterestStepMonths();
        BigDecimal faceValue = bond.getFaceValue();
        BigDecimal totalInterest = BigDecimal.ZERO;

        for (int i = 0; i < rates.size(); i++) {
            LocalDate stepStart = accrualStart.plusMonths((long) i * stepMonths);
            LocalDate stepEnd = accrualStart.plusMonths((long) (i + 1) * stepMonths);

            if (!stepStart.isBefore(effectiveEnd)) break;

            LocalDate windowEnd = stepEnd.isAfter(effectiveEnd) ? effectiveEnd : stepEnd;

            long daysElapsed = ChronoUnit.DAYS.between(stepStart, windowEnd);
            long daysInStep = ChronoUnit.DAYS.between(stepStart, stepEnd);

            // Annual rate → period rate → partial fraction
            // periodYield = annualRate * (stepMonths / 12)
            // partialYield = periodYield * (daysElapsed / daysInStep)
            BigDecimal annualRate = rates.get(i)
                    .divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
            BigDecimal stepFraction = BigDecimal.valueOf((double) daysElapsed / daysInStep);
            BigDecimal periodYears = BigDecimal.valueOf(stepMonths).divide(BigDecimal.valueOf(12), 10, RoundingMode.HALF_UP);

            BigDecimal stepInterest = faceValue
                    .multiply(annualRate)
                    .multiply(periodYears)
                    .multiply(stepFraction);

            totalInterest = totalInterest.add(stepInterest);
        }

        return totalInterest.setScale(0, RoundingMode.HALF_UP);
    }

    /**
     * Flat-rate simple interest on a 365-day year.
     */
    private BigDecimal computeFlatInterest(SavingsBond bond,
                                           LocalDate accrualStart,
                                           LocalDate effectiveEnd) {
        if (bond.getInterestRatePercent() == null) return BigDecimal.ZERO;

        long days = ChronoUnit.DAYS.between(accrualStart, effectiveEnd);
        BigDecimal rate = bond.getInterestRatePercent()
                .divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
        BigDecimal years = BigDecimal.valueOf(days).divide(BigDecimal.valueOf(365), 10, RoundingMode.HALF_UP);

        return bond.getFaceValue().multiply(rate).multiply(years)
                .setScale(0, RoundingMode.HALF_UP);
    }

    /**
     * Builds the ordered list of annual interest rates, one per step window.
     * Rates are linearly distributed from {@code startingInterestRatePercent}
     * to {@code endingInterestRatePercent}.
     */
    private List<BigDecimal> buildStepRates(SavingsBond bond) {
        int totalMonths = resolveDurationMonths(bond);
        int stepMonths = bond.getInterestStepMonths();
        int steps = Math.max(1, totalMonths / stepMonths);

        BigDecimal start = bond.getStartingInterestRatePercent();
        BigDecimal end = bond.getEndingInterestRatePercent();

        if (steps == 1) return List.of(start);

        BigDecimal increment = end.subtract(start)
                .divide(BigDecimal.valueOf(steps - 1), 10, RoundingMode.HALF_UP);

        List<BigDecimal> rates = new ArrayList<>(steps);
        for (int i = 0; i < steps; i++) {
            rates.add(start.add(increment.multiply(BigDecimal.valueOf(i))));
        }
        return rates;
    }

    private int resolveDurationMonths(SavingsBond bond) {
        if (bond.getDurationMonths() != null) return bond.getDurationMonths();
        return (int) ChronoUnit.MONTHS.between(bond.getBondStartingDate(), bond.getMaturityDate());
    }

    // ── Expected maturity value ──────────────────────────────────────────────

    private BigDecimal computeExpectedMaturityValue(SavingsBond bond) {
        BigDecimal interest = computeAccruedInterest(bond, bond.getMaturityDate());
        return bond.getFaceValue().add(interest);
    }

    // ── Early redemption ─────────────────────────────────────────────────────

    /**
     * Returns {@code true} when {@code queryDate} falls within a free-redemption
     * window.  Free windows recur every {@code freeRedemptionPeriodMonths} months
     * from {@code bondStartingDate} and stay open for {@code freeRedemptionWindowDays}
     * days (inclusive on both ends).
     */
    private boolean isInFreeRedemptionWindow(SavingsBond bond, LocalDate queryDate) {
        if (bond.getFreeRedemptionPeriodMonths() == null
                || bond.getFreeRedemptionWindowDays() == null) {
            return false;
        }

        LocalDate start = bond.getBondStartingDate();
        int periodMonths = bond.getFreeRedemptionPeriodMonths();
        int windowDays = bond.getFreeRedemptionWindowDays();

        for (int period = 1; ; period++) {
            LocalDate windowStart = start.plusMonths((long) period * periodMonths);
            LocalDate windowEnd = windowStart.plusDays(windowDays);

            // Past maturity – no more windows
            if (windowStart.isAfter(bond.getMaturityDate())) break;

            if (!queryDate.isBefore(windowStart) && !queryDate.isAfter(windowEnd)) {
                return true;
            }

            // Future windows are irrelevant for a past queryDate
            if (windowStart.isAfter(queryDate)) break;
        }
        return false;
    }

    /**
     * Calculates the early-redemption fee in HUF.
     * Returns {@code 0} when:
     * <ul>
     *   <li>the bond has already matured on {@code queryDate},</li>
     *   <li>the date falls in a free-redemption window, or</li>
     *   <li>no fee is defined on the bond.</li>
     * </ul>
     */
    private BigDecimal computeEarlyRedemptionFee(SavingsBond bond,
                                                 LocalDate queryDate,
                                                 boolean inFreeWindow) {
        if (!queryDate.isBefore(bond.getMaturityDate())) return BigDecimal.ZERO;
        if (inFreeWindow)                                return BigDecimal.ZERO;
        if (bond.getEarlyRedemptionFeePercent() == null) return BigDecimal.ZERO;

        return bond.getFaceValue()
                .multiply(bond.getEarlyRedemptionFeePercent())
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
    }

    // ── Mapping ──────────────────────────────────────────────────────────────

    private SavingsBond mapToEntity(SavingsBondRequest req) {
        SavingsBond bond = new SavingsBond();
        bond.setName(req.name());
        bond.setBondType(req.bondType());
        bond.setPurchaseDate(req.purchaseDate());
        bond.setBondStartingDate(req.bondStartingDate());
        bond.setMaturityDate(req.maturityDate());
        bond.setDurationMonths(req.durationMonths());
        bond.setFaceValue(req.faceValue());
        bond.setInterestRatePercent(req.interestRatePercent());
        bond.setStartingInterestRatePercent(req.startingInterestRatePercent());
        bond.setEndingInterestRatePercent(req.endingInterestRatePercent());
        bond.setInterestStepMonths(req.interestStepMonths());
        bond.setEarlyRedemptionFeePercent(req.earlyRedemptionFeePercent());
        bond.setFreeRedemptionPeriodMonths(req.freeRedemptionPeriodMonths());
        bond.setFreeRedemptionWindowDays(req.freeRedemptionWindowDays());
        bond.setExpectedMaturityValue(req.expectedMaturityValue());
        bond.setNotes(req.notes());
        return bond;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    @FunctionalInterface
    private interface FieldExtractor<T> {
        BigDecimal extract(T item);
    }

    private BigDecimal sum(List<BondCalculationResult> list,
                           FieldExtractor<BondCalculationResult> extractor) {
        return list.stream()
                .map(extractor::extract)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal orZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}


package dev.attilatorok.radar.loan.service;

import dev.attilatorok.radar.loan.dto.LoanComponentRequest;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.dto.LoanRecommendationRequest;
import dev.attilatorok.radar.loan.dto.LoanRecommendationResult;
import dev.attilatorok.radar.loan.dto.RecommendedStrategy;
import dev.attilatorok.radar.loan.entity.LoanType;
import dev.attilatorok.radar.loan.model.HousingSubsidyRules;
import dev.attilatorok.radar.loan.model.HousingSubsidyRules.Eligibility;
import dev.attilatorok.radar.loan.model.SubsidyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Builds up to three legal financing mixes and ranks them by total cost.
 * Stateless: the API layer supplies savings and listing data before this runs.
 */
@Service
@RequiredArgsConstructor
public class LoanOptimizerService {

    private enum BabaPolicy { IF_ELIGIBLE, IF_PLANNED, NEVER }
    private enum Kind { MIX, WEKERLE, MARKET }

    private final LoanCalculatorService calculators;

    public LoanRecommendationResult recommend(LoanRecommendationRequest request) {
        return recommend(request, true);
    }

    /**
     * @param searchAffordable when true and no mix passes JTM, binary-search a cheaper price
     */
    public LoanRecommendationResult recommend(LoanRecommendationRequest request, boolean searchAffordable) {
        SubsidyContext ctx = SubsidyContext.from(request);
        List<String> warnings = new ArrayList<>();
        if (!ctx.sqmKnown()) {
            warnings.add("Az alapterület nem ismert, ezért az 1,5 M Ft/m²-es Wekerle Plusz plafon nem ellenőrizhető.");
        }
        if (ctx.propertyPrice().signum() <= 0) {
            warnings.add("Az ingatlan ára hiányzik vagy nulla.");
            return new LoanRecommendationResult(List.of(), warnings, null);
        }

        List<Draft> drafts = new ArrayList<>();

        List<String> mixNotes = new ArrayList<>();
        Optional<Draft> csokBranch = allocate(ctx, true, false, true, BabaPolicy.IF_ELIGIBLE, false, mixNotes);
        Optional<Draft> wekerleBranch = allocate(ctx, false, true, false, BabaPolicy.IF_ELIGIBLE, true, mixNotes);
        pickCheaper(csokBranch, wekerleBranch).ifPresent(d -> drafts.add(d.as(Kind.MIX)));

        List<String> focusNotes = new ArrayList<>();
        allocate(ctx, false, true, false, BabaPolicy.IF_PLANNED, true, focusNotes)
                .ifPresent(d -> drafts.add(d.as(Kind.WEKERLE)));

        List<String> marketNotes = new ArrayList<>();
        allocate(ctx, false, false, false, BabaPolicy.NEVER, false, marketNotes)
                .ifPresent(d -> drafts.add(d.as(Kind.MARKET)));

        List<Draft> distinct = dedupe(drafts);
        boolean anyCompliant = distinct.stream().anyMatch(d -> d.jtmCompliant);
        List<Draft> visible = anyCompliant
                ? distinct.stream().filter(d -> d.jtmCompliant).toList()
                : distinct;

        if (visible.isEmpty()) {
            warnings.addAll(mixNotes);
            warnings.addAll(focusNotes);
            warnings.addAll(marketNotes);
            if (warnings.stream().noneMatch(w -> w.contains("önerő") || w.contains("ára"))) {
                warnings.add("Egyik hitelkonstrukció sem érhető el ezekkel a paraméterekkel.");
            }
        } else if (!anyCompliant) {
            warnings.add("Egyik mix havi törlesztője sem fér bele a JTM-korlátba.");
        }

        distinct.sort(Comparator.comparing(Draft::cost).thenComparing(Draft::monthlyPost));
        visible = new ArrayList<>(visible);
        visible.sort(Comparator.comparing(Draft::cost).thenComparing(Draft::monthlyPost));

        BigDecimal maxAffordable = null;
        if (searchAffordable && !anyCompliant && ctx.propertyPrice().signum() > 0) {
            maxAffordable = searchMaxAffordable(ctx);
            if (maxAffordable != null) {
                warnings.add("JTM-kompatibilis felső ár körülbelül "
                        + maxAffordable.toPlainString() + " Ft.");
            }
        }

        List<RecommendedStrategy> strategies = new ArrayList<>();
        boolean recommendedSet = false;
        for (Draft draft : visible) {
            boolean recommended = draft.jtmCompliant && !recommendedSet;
            if (recommended) recommendedSet = true;
            strategies.add(draft.toStrategy(recommended, draft.jtmCompliant ? null : maxAffordable));
        }
        return new LoanRecommendationResult(strategies, dedupeText(warnings), maxAffordable);
    }

    private Optional<Draft> pickCheaper(Optional<Draft> a, Optional<Draft> b) {
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        return a.get().cost().compareTo(b.get().cost()) <= 0 ? a : b;
    }

    private List<Draft> dedupe(List<Draft> drafts) {
        Map<String, Draft> map = new LinkedHashMap<>();
        for (Draft draft : drafts) {
            map.putIfAbsent(draft.signature(), draft);
        }
        return new ArrayList<>(map.values());
    }

    private BigDecimal searchMaxAffordable(SubsidyContext ctx) {
        BigDecimal low = new BigDecimal("1000000");
        BigDecimal high = ctx.propertyPrice();
        if (high.compareTo(low) < 0) return null;
        BigDecimal best = null;
        for (int i = 0; i < 28 && low.compareTo(high) <= 0; i++) {
            BigDecimal mid = low.add(high).divide(new BigDecimal("2"), 0, RoundingMode.HALF_UP);
            if (hasCompliantMix(ctx.withPrice(mid))) {
                best = mid;
                low = mid.add(BigDecimal.ONE);
            } else {
                high = mid.subtract(BigDecimal.ONE);
            }
        }
        return best;
    }

    private boolean hasCompliantMix(SubsidyContext ctx) {
        List<String> ignore = new ArrayList<>();
        return allocate(ctx, true, false, true, BabaPolicy.IF_ELIGIBLE, false, ignore).filter(d -> d.jtmCompliant).isPresent()
                || allocate(ctx, false, true, false, BabaPolicy.IF_ELIGIBLE, true, ignore).filter(d -> d.jtmCompliant).isPresent()
                || allocate(ctx, false, false, false, BabaPolicy.NEVER, false, ignore).filter(d -> d.jtmCompliant).isPresent();
    }

    private Optional<Draft> allocate(SubsidyContext ctx,
                                     boolean wantCsok,
                                     boolean wantWekerle,
                                     boolean wantFalusi,
                                     BabaPolicy babaPolicy,
                                     boolean requireWekerle,
                                     List<String> failures) {
        Eligibility csok = HousingSubsidyRules.csok(ctx);
        Eligibility wekerle = HousingSubsidyRules.wekerle(ctx);
        Eligibility falusi = HousingSubsidyRules.falusi(ctx);
        Eligibility baba = HousingSubsidyRules.babavaro(ctx);

        boolean csokOn = wantCsok && csok.eligible();
        boolean wekerleOn = wantWekerle && wekerle.eligible();
        boolean falusiOn = wantFalusi && falusi.eligible();
        boolean babaOn = switch (babaPolicy) {
            case NEVER -> false;
            case IF_ELIGIBLE -> baba.eligible();
            case IF_PLANNED -> baba.eligible() && ctx.plannedChildren() >= 1;
        };

        if (requireWekerle && !wekerleOn) {
            failures.addAll(wekerle.reasons());
            return Optional.empty();
        }
        if (!csokOn && !wekerleOn && !falusiOn && !babaOn && (wantCsok || wantWekerle || wantFalusi)) {
            if (wantCsok) failures.addAll(csok.reasons());
            return Optional.empty();
        }

        BigDecimal price = ctx.propertyPrice();
        BigDecimal taxFull = money(price.multiply(HousingSubsidyRules.TRANSFER_TAX_RATE));
        boolean waiveTax = csokOn || falusiOn;
        BigDecimal tax = waiveTax ? BigDecimal.ZERO : taxFull;
        BigDecimal legal = money(price.multiply(HousingSubsidyRules.LEGAL_COST_RATE));
        BigDecimal uses = price.add(tax).add(legal);
        BigDecimal cash = ctx.availableCash().max(BigDecimal.ZERO);
        BigDecimal cashUsed = cash.min(uses);
        BigDecimal gap = uses.subtract(cashUsed);

        BigDecimal grant = falusiOn ? HousingSubsidyRules.falusiGrant(ctx).min(gap) : BigDecimal.ZERO;
        gap = gap.subtract(grant);

        BigDecimal babaAmt = babaOn ? HousingSubsidyRules.BABAVARO_MAX.min(gap) : BigDecimal.ZERO;
        gap = gap.subtract(babaAmt);

        BigDecimal subsidized = BigDecimal.ZERO;
        LoanType subsidizedType = null;
        BigDecimal subsidizedRate = null;
        if (csokOn) {
            subsidized = HousingSubsidyRules.csokMax(ctx).min(gap);
            subsidizedType = LoanType.CSOK_PLUSZ;
            subsidizedRate = new BigDecimal("3");
            gap = gap.subtract(subsidized);
        } else if (wekerleOn) {
            subsidized = HousingSubsidyRules.WEKERLE_MAX.min(gap);
            subsidizedType = LoanType.WEKERLE_PLUSZ;
            subsidizedRate = HousingSubsidyRules.wekerleRate(ctx);
            gap = gap.subtract(subsidized);
        }

        BigDecimal falusiLoan = falusiOn ? HousingSubsidyRules.falusiLoanMax(ctx).min(gap) : BigDecimal.ZERO;
        gap = gap.subtract(falusiLoan);
        BigDecimal piaci = gap.max(BigDecimal.ZERO);

        BigDecimal minDown = money(price.multiply(HousingSubsidyRules.minDownPaymentRatio(ctx)));
        BigDecimal recognized = cash.add(babaAmt.multiply(HousingSubsidyRules.BABAVARO_EQUITY_RATIO));
        if (recognized.compareTo(minDown) < 0) {
            failures.add("Az önerő nem éri el a törvényi minimumot ("
                    + minDown.toPlainString()
                    + " Ft). Házasságkötéssel a Babaváró 75%-a önerőként beszámítható.");
            return Optional.empty();
        }

        List<LoanComponentResult> components = new ArrayList<>();
        if (grant.signum() > 0) {
            components.add(calc(LoanType.FALUSI_CSOK, grant, null, ctx));
        }
        if (babaAmt.signum() > 0) {
            components.add(calc(LoanType.BABAVARO, babaAmt, BigDecimal.ZERO, ctx));
        }
        if (subsidized.signum() > 0 && subsidizedType != null) {
            components.add(calc(subsidizedType, subsidized, subsidizedRate, ctx));
        }
        if (falusiLoan.signum() > 0) {
            components.add(calc(LoanType.FALUSI_CSOK_HITEL, falusiLoan, new BigDecimal("3"), ctx));
        }
        if (piaci.signum() > 0) {
            components.add(calc(LoanType.PIACI, piaci, HousingSubsidyRules.piaciRate(ctx), ctx));
        }

        BigDecimal year1 = sum(components, LoanComponentResult::getMonthlyPaymentYear1);
        BigDecimal post = sum(components, LoanComponentResult::getMonthlyPaymentFromYear2);
        BigDecimal debtService = ctx.existingDebt().add(sum(components, c ->
                c.getMonthlyPaymentYear1().max(c.getMonthlyPaymentFromYear2())));
        boolean fixedTen = components.stream()
                .filter(c -> c.getLoanType() != LoanType.BABAVARO && c.getLoanType() != LoanType.FALUSI_CSOK)
                .allMatch(c -> c.getTermYears() >= 10);
        BigDecimal ratio = HousingSubsidyRules.jtmLimitRatio(ctx.netIncome(), fixedTen);
        BigDecimal limit = money(ctx.netIncome().multiply(ratio));
        boolean jtmOk = ctx.netIncome().signum() > 0 && debtService.compareTo(limit) <= 0;
        double jtmPct = ctx.netIncome().signum() == 0
                ? 0
                : debtService.multiply(new BigDecimal("100"))
                .divide(ctx.netIncome(), 2, RoundingMode.HALF_UP)
                .doubleValue();

        BigDecimal repayment = sum(components, LoanComponentResult::getTotalRepaymentBase);
        BigDecimal forgiveness = components.stream()
                .filter(c -> c.getLoanType() == LoanType.CSOK_PLUSZ || c.getLoanType() == LoanType.BABAVARO)
                .map(LoanComponentResult::getTotalForgiven)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal interest = components.stream()
                .filter(c -> c.getLoanType() != LoanType.FALUSI_CSOK)
                .map(c -> c.getTotalRepaymentBase().subtract(c.getApprovedAmount()).max(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<String> notes = new ArrayList<>();
        List<String> strategyWarnings = new ArrayList<>();
        if (csokOn) {
            notes.add("CSOK Plusz: 4% vagyonszerzési illetékmentesség a teljes vételárra.");
        }
        if (falusiOn) {
            notes.add("Falusi CSOK vissza nem térítendő támogatás és 4% illetékmentesség.");
        }
        if (wekerleOn) {
            notes.add(ctx.newBuild()
                    ? "Wekerle Plusz 3% (új építésű). Folyósítás a saját erő és a piaci hitel után, utolsóként."
                    : "Wekerle Plusz 5% (használt). Folyósítás a saját erő és a piaci hitel után, utolsóként.");
        }
        if (babaOn) {
            notes.add("A Babaváró 75%-a beszámít a törvényi önerőbe.");
        }
        if (!csokOn) {
            notes.add("Nincs CSOK Plusz gyermekvállalási kötelezettség.");
        }
        if (!jtmOk) {
            strategyWarnings.add(ctx.netIncome().signum() <= 0
                    ? "A nettó jövedelem hiányzik, a JTM nem ellenőrizhető."
                    : "A havi törlesztő meghaladja a JTM-korlátot.");
        }
        boolean requiresMarriage = (csokOn || babaOn) && !ctx.profileMarried();
        if (requiresMarriage) {
            notes.add("Ez a mix csak akkor elérhető, ha a vásárláskor házasok.");
        }

        BigDecimal cost = repayment.subtract(forgiveness).add(tax).add(legal);
        return Optional.of(new Draft(
                components, year1, post, cashUsed, taxFull.subtract(tax), forgiveness,
                repayment, interest, jtmPct, jtmOk, notes, strategyWarnings,
                requiresMarriage, cost));
    }

    private LoanComponentResult calc(LoanType type, BigDecimal amount, BigDecimal rate, SubsidyContext ctx) {
        int term = termFor(type, ctx.preferredTermYears());
        return calculators.calculateComponent(new LoanComponentRequest(
                type,
                amount,
                term,
                rate,
                ctx.existingChildren(),
                ctx.plannedChildren(),
                ctx.plannedChildren(),
                null));
    }

    private int termFor(LoanType type, int preferred) {
        if (type == LoanType.FALUSI_CSOK) return 0;
        int capYears = type.maxTermYears > 0 ? type.maxTermYears : preferred;
        int term = Math.min(Math.max(preferred, 1), capYears);
        if (type == LoanType.CSOK_PLUSZ || type == LoanType.FALUSI_CSOK_HITEL) {
            term = Math.max(term, 10);
        }
        if (type == LoanType.BABAVARO) {
            term = Math.max(term, 5);
        }
        return term;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP);
    }

    private static BigDecimal sum(List<LoanComponentResult> list,
                                  java.util.function.Function<LoanComponentResult, BigDecimal> fn) {
        return list.stream().map(fn).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static List<String> dedupeText(List<String> lines) {
        return new ArrayList<>(new LinkedHashMap<String, Boolean>() {{
            lines.forEach(line -> put(line, Boolean.TRUE));
        }}.keySet());
    }

    private record Draft(
            List<LoanComponentResult> components,
            BigDecimal year1,
            BigDecimal monthlyPost,
            BigDecimal cashUsed,
            BigDecimal taxSaved,
            BigDecimal forgiveness,
            BigDecimal repayment,
            BigDecimal interest,
            double jtmPct,
            boolean jtmCompliant,
            List<String> notes,
            List<String> warnings,
            boolean requiresMarriage,
            BigDecimal cost,
            Kind kind
    ) {
        Draft(List<LoanComponentResult> components,
              BigDecimal year1,
              BigDecimal monthlyPost,
              BigDecimal cashUsed,
              BigDecimal taxSaved,
              BigDecimal forgiveness,
              BigDecimal repayment,
              BigDecimal interest,
              double jtmPct,
              boolean jtmCompliant,
              List<String> notes,
              List<String> warnings,
              boolean requiresMarriage,
              BigDecimal cost) {
            this(components, year1, monthlyPost, cashUsed, taxSaved, forgiveness, repayment, interest,
                    jtmPct, jtmCompliant, notes, warnings, requiresMarriage, cost, null);
        }

        Draft as(Kind kind) {
            return new Draft(components, year1, monthlyPost, cashUsed, taxSaved, forgiveness, repayment,
                    interest, jtmPct, jtmCompliant, notes, warnings, requiresMarriage, cost, kind);
        }

        String signature() {
            return components.stream()
                    .map(c -> c.getLoanType().name() + ":" + c.getApprovedAmount().toPlainString())
                    .sorted()
                    .reduce((a, b) -> a + "|" + b)
                    .orElse("cash");
        }

        RecommendedStrategy toStrategy(boolean recommended, BigDecimal maxAffordable) {
            Kind resolved = kind == null ? Kind.MIX : kind;
            String name = switch (resolved) {
                case WEKERLE -> "Wekerle Plusz fókusz";
                case MARKET -> "Piaci alap";
                case MIX -> "Legolcsóbb támogatott mix";
            };
            String badge = switch (resolved) {
                case WEKERLE -> requiresMarriage
                        ? "Gyermekvállalási kockázat nélkül"
                        : "Házasság nélkül is elérhető";
                case MARKET -> "Támogatás nélküli viszonyítási alap";
                case MIX -> components.stream().noneMatch(c -> c.getLoanType() == LoanType.CSOK_PLUSZ)
                        ? "Gyermekvállalási kockázat nélkül"
                        : "Legkisebb teljes költség";
            };
            if (recommended) {
                badge = "Legjobb konstrukció";
            }
            return new RecommendedStrategy(
                    name,
                    badge,
                    recommended,
                    requiresMarriage,
                    components,
                    year1,
                    monthlyPost,
                    cashUsed,
                    taxSaved,
                    forgiveness,
                    repayment,
                    interest,
                    jtmPct,
                    jtmCompliant,
                    maxAffordable,
                    notes,
                    warnings);
        }
    }
}

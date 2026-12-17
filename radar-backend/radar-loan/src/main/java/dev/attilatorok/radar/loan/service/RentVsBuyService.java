package dev.attilatorok.radar.loan.service;

import dev.attilatorok.radar.loan.dto.CliffAlert;
import dev.attilatorok.radar.loan.dto.LoanComponentResult;
import dev.attilatorok.radar.loan.dto.LoanRecommendationRequest;
import dev.attilatorok.radar.loan.dto.LoanRecommendationResult;
import dev.attilatorok.radar.loan.dto.MonthlyPurchaseTimingPoint;
import dev.attilatorok.radar.loan.dto.MonthlyTrajectoryPoint;
import dev.attilatorok.radar.loan.dto.RecommendedStrategy;
import dev.attilatorok.radar.loan.dto.RentStep;
import dev.attilatorok.radar.loan.dto.RentVsBuyRequest;
import dev.attilatorok.radar.loan.dto.RentVsBuyResult;
import dev.attilatorok.radar.loan.entity.LoanType;
import dev.attilatorok.radar.loan.model.HousingSubsidyRules;
import dev.attilatorok.radar.loan.model.PropertyType;
import dev.attilatorok.radar.loan.model.SubsidyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Compares buying in each of the next N months with staying a renter.
 * User savings compound monthly; the partner's lump sum does not.
 */
@Service
@RequiredArgsConstructor
public class RentVsBuyService {

    private static final String[] MONTHS = {
            "január", "február", "március", "április", "május", "június",
            "július", "augusztus", "szeptember", "október", "november", "december"
    };

    private final LoanOptimizerService optimizer;

    public RentVsBuyResult simulate(RentVsBuyRequest request) {
        Inputs in = Inputs.from(request);
        List<String> warnings = new ArrayList<>();
        if (in.price0 <= 0) {
            warnings.add("Az ingatlan ára hiányzik vagy nulla.");
            return new RentVsBuyResult(null, "Adja meg az ingatlan árát.",
                    "Számításhoz kell egy vételár.", null, null, null,
                    List.of(), List.of(), List.of(), warnings, BigDecimal.ZERO);
        }
        if (in.sqm == null) {
            warnings.add("Az alapterület nem ismert, ezért az 1,5 M Ft/m²-es Wekerle Plusz plafon nem ellenőrizhető.");
        }

        int horizon = clamp(in.horizon, 120, 300);
        int maxWait = Math.min(clamp(in.maxWait, 0, 120), horizon);
        double growth = Math.pow(1.0 + in.yield, 1.0 / 12.0);

        double[] savings = new double[horizon + 1];
        savings[0] = in.userSavings;
        for (int t = 0; t < horizon; t++) {
            savings[t + 1] = savings[t] * growth + in.monthly;
        }
        double rentOnlyTerminal = savings[horizon] + in.partner;

        List<CliffAlert> cliffs = new ArrayList<>();
        List<MonthlyPurchaseTimingPoint> series = new ArrayList<>();
        boolean[] feasible = new boolean[maxWait + 1];
        double[] terminal = new double[maxWait + 1];
        RecommendedStrategy[] chosen = new RecommendedStrategy[maxWait + 1];

        Double prevPrice = null;
        int prevApplicant = in.applicantAge;
        int prevPartner = in.partnerAge;

        for (int m = 0; m <= maxWait; m++) {
            int years = m / 12;
            int applicant = in.applicantAge + years;
            int partner = in.partnerAge + years;
            double price = in.price0 * Math.pow(1.0 + in.appreciation, m / 12.0);
            double equity = savings[m] + in.partner;

            List<String> monthCliffs = (m > 0 && prevPrice != null)
                    ? crossed(in, m, prevPrice, price, prevApplicant, prevPartner, applicant, partner)
                    : List.of();
            for (String message : monthCliffs) {
                cliffs.add(new CliffAlert(m, message));
            }
            String cliffHere = monthCliffs.isEmpty() ? null : String.join(" ", monthCliffs);

            LoanRecommendationResult recommendation = optimizer.recommend(
                    toRequest(in, price, equity, applicant, partner), false);
            RecommendedStrategy strategy = recommendation.strategies().stream()
                    .filter(RecommendedStrategy::recommended)
                    .findFirst()
                    .orElse(recommendation.strategies().isEmpty() ? null : recommendation.strategies().get(0));

            BigDecimal rentBill = money(rentAt(in, m) + in.rentUtil);
            if (strategy == null) {
                feasible[m] = false;
                terminal[m] = rentOnlyTerminal;
                series.add(point(in, m, price, equity, null, null, rentBill, null, null, false, cliffHere));
            } else {
                feasible[m] = true;
                chosen[m] = strategy;
                double nw = wealthAtHorizon(in, m, horizon, savings, growth, strategy);
                terminal[m] = nw;
                BigDecimal loan = loanAmount(strategy);
                series.add(point(in, m, price, equity, loan, strategy.totalMonthlyPaymentPostYear1(),
                        rentBill, money(nw), money(nw - rentOnlyTerminal),
                        subsidyStillOpen(in, price, equity, applicant, partner), cliffHere));
            }
            prevPrice = price;
            prevApplicant = applicant;
            prevPartner = partner;
        }

        Integer optimal = null;
        double best = Double.NEGATIVE_INFINITY;
        for (int m = 0; m <= maxWait; m++) {
            if (!feasible[m]) continue;
            if (terminal[m] > best) {
                best = terminal[m];
                optimal = m;
            }
        }

        Path rent = rentPath(in, horizon, savings);
        Path buyNow = feasible[0] ? ownershipPath(in, 0, horizon, savings, growth, chosen[0]) : rent;
        Path buyOpt = optimal == null ? rent
                : (optimal == 0 ? buyNow : ownershipPath(in, optimal, horizon, savings, growth, chosen[optimal]));

        Integer breakEven = null;
        Integer cashParity = null;
        Integer unrecoverableParity = null;
        if (feasible[0]) {
            for (int t = 0; t <= horizon; t++) {
                if (breakEven == null && buyNow.netWorth[t] > rent.netWorth[t]) breakEven = t;
                if (cashParity == null && rent.outflow[t] > buyNow.outflow[t]) cashParity = t;
            }
            unrecoverableParity = unrecoverableMonth(in, horizon, chosen[0]);
        }

        String label = optimal == null
                ? "Nincs finanszírozható vásárlási hónap"
                : dateLabel(in.asOf, optimal);
        String explanation = explain(optimal, label, unrecoverableParity, cashParity);

        double taxAndLegal = 0;
        if (feasible[0] && chosen[0] != null) {
            double purchasePrice = in.price0;
            double tax = Math.max(0, purchasePrice * 0.04 - chosen[0].transferTaxSaved().doubleValue());
            taxAndLegal = tax + purchasePrice * 0.005;
        }
        double cumRent = 0;
        double cumSunk = 0;
        double cumPrincipal = 0;
        List<MonthlyTrajectoryPoint> trajectories = new ArrayList<>();
        for (int t = 0; t <= horizon; t++) {
            cumRent += rentAt(in, t);
            if (feasible[0]) {
                if (t == 0) {
                    cumSunk += taxAndLegal;
                } else {
                    cumSunk += buyNow.interest[t] + priceAt(in, t) * in.maintenance / 12.0;
                    cumPrincipal += buyNow.principal[t];
                }
            }
            trajectories.add(new MonthlyTrajectoryPoint(
                    t,
                    money(rent.netWorth[t]),
                    money(buyNow.netWorth[t]),
                    money(buyOpt.netWorth[t]),
                    money(rent.outflow[t]),
                    money(buyNow.outflow[t]),
                    money(buyOpt.outflow[t]),
                    money(buyNow.interest[t]),
                    money(buyNow.principal[t]),
                    money(cumRent),
                    money(cumSunk),
                    money(cumPrincipal)));
        }

        return new RentVsBuyResult(
                optimal,
                label,
                explanation,
                breakEven,
                cashParity,
                unrecoverableParity,
                series,
                trajectories,
                cliffs,
                warnings,
                money(rentAlreadyPaid(in)));
    }

    private MonthlyPurchaseTimingPoint point(Inputs in, int month,
                                             double price,
                                             double equity,
                                             BigDecimal loan,
                                             BigDecimal payment,
                                             BigDecimal rentBill,
                                             BigDecimal terminal,
                                             BigDecimal advantage,
                                             boolean subsidy,
                                             String cliff) {
        return new MonthlyPurchaseTimingPoint(
                month, dateLabel(in.asOf, month), money(price), money(equity),
                loan, payment, rentBill, terminal, advantage, subsidy, cliff);
    }

    /**
     * Wealth-maximising month, plus the two earlier crossovers:
     * thrown-away cost (interest, upkeep, tax) and the full monthly bill.
     */
    private static String explain(Integer optimal, String label, Integer unrecoverable, Integer cashFlow) {
        if (optimal == null) {
            return "A vizsgált időszakban egyik hónapban sem jön ki a vásárlás a megadott önerővel és JTM-mel.";
        }
        StringBuilder text = new StringBuilder();
        if (optimal == 0) {
            text.append("A vizsgált időtáv végén a legnagyobb vagyont az azonnali vásárlás adja. ");
        } else {
            text.append(label).append(" adja a legnagyobb vagyont a vizsgált időtáv végén. ");
        }
        text.append("A lakás értéke mínusz a fennálló hitel a tiéd; a törlesztő tőkerésze nem kiadás, hanem a saját lakásodba épül. ");
        if (unrecoverable != null) {
            text.append("A kidobott pénz (kamat, karbantartás, illeték) alapján ")
                    .append(monthPhrase(unrecoverable)).append(" éri meg a saját lakás. ");
        }
        if (cashFlow != null) {
            text.append("A teljes havi számla ").append(monthPhrase(cashFlow))
                    .append(" lesz olcsóbb, mint az albérlet, mert a törlesztő fix, a bérleti díj viszont nő.");
        }
        return text.toString().trim();
    }

    private static String monthPhrase(int month) {
        if (month <= 0) return "már az elején";
        return "a " + month + ". hónaptól";
    }

    private double wealthAtHorizon(Inputs in, int buyMonth, int horizon, double[] savings,
                                   double growth, RecommendedStrategy strategy) {
        return ownershipPath(in, buyMonth, horizon, savings, growth, strategy).netWorth[horizon];
    }

    private Path rentPath(Inputs in, int horizon, double[] savings) {
        Path path = new Path(horizon);
        for (int t = 0; t <= horizon; t++) {
            path.netWorth[t] = savings[t] + in.partner;
            path.outflow[t] = rentAt(in, t) + in.rentUtil;
        }
        return path;
    }

    /**
     * Purchase closes at the end of {@code buyMonth}. That month's housing bill is still rent.
     * Ownership cash-flow starts the following month. Net worth at the purchase month is
     * property value minus loan principal plus leftover equity.
     */
    private Path ownershipPath(Inputs in, int buyMonth, int horizon, double[] savings,
                               double growth, RecommendedStrategy strategy) {
        Path path = rentPath(in, horizon, savings);
        double price = in.price0 * Math.pow(1.0 + in.appreciation, buyMonth / 12.0);
        double equity = savings[buyMonth] + in.partner;
        double side = equity - strategy.requiredCashDownPayment().doubleValue();
        LoanBook book = LoanBook.open(strategy);
        path.netWorth[buyMonth] = priceAt(in, buyMonth) - book.balance + side;
        path.outflow[buyMonth] = rentAt(in, buyMonth) + in.rentUtil;

        for (int t = buyMonth + 1; t <= horizon; t++) {
            double property = priceAt(in, t);
            double maintenance = property * in.maintenance / 12.0;
            LoanBook.Due due = book.due();
            path.outflow[t] = due.payment + in.ownUtil + maintenance;
            path.interest[t] = due.interest;
            path.principal[t] = due.principal;
            book.step();
            double surplus = in.monthly + (rentAt(in, t) + in.rentUtil) - path.outflow[t];
            side = side * growth + surplus;
            path.netWorth[t] = property - book.balance + side;
        }
        return path;
    }

    private Integer unrecoverableMonth(Inputs in, int horizon, RecommendedStrategy strategy) {
        LoanBook book = LoanBook.open(strategy);
        double cumRent = 0;
        double cumOwn = 0;
        double price = in.price0;
        double tax = Math.max(0, price * 0.04 - strategy.transferTaxSaved().doubleValue());
        double legal = price * 0.005;
        for (int t = 0; t <= horizon; t++) {
            cumRent += rentAt(in, t);
            if (t == 0) {
                cumOwn += tax + legal;
            }
            if (t >= 1) {
                double property = priceAt(in, t);
                LoanBook.Due due = book.due();
                cumOwn += due.interest + property * in.maintenance / 12.0;
                book.step();
            }
            if (cumRent >= cumOwn && cumRent > 0) return t;
        }
        return null;
    }

    private boolean subsidyStillOpen(Inputs in, double price, double equity, int applicant, int partner) {
        SubsidyContext ctx = context(in, price, equity, applicant, partner);
        return HousingSubsidyRules.wekerle(ctx).eligible()
                || HousingSubsidyRules.csok(ctx).eligible()
                || HousingSubsidyRules.babavaro(ctx).eligible()
                || HousingSubsidyRules.falusi(ctx).eligible();
    }

    private List<String> crossed(Inputs in, int month, double prevPrice, double price,
                                 int prevApplicant, int prevPartner, int applicant, int partner) {
        List<String> messages = new ArrayList<>();
        double flatCap = 100_000_000d;
        double houseCap = 150_000_000d;
        double wekerleCap = in.propertyType == PropertyType.HOUSE ? houseCap : flatCap;
        if (prevPrice <= wekerleCap && price > wekerleCap) {
            String capLabel = in.propertyType == PropertyType.HOUSE ? "150M" : "100M";
            messages.add("Figyelem: A " + month + ". hónapban az ingatlan ára átlépi a "
                    + capLabel + " Ft-os Wekerle+ plafont!");
        }
        if (in.firstHome && in.propertyType == PropertyType.HOUSE && prevPrice <= flatCap && price > flatCap) {
            messages.add("Figyelem: A " + month + ". hónapban az ingatlan ára átlépi a 100M Ft-os CSOK Plusz plafont!");
        }
        if (!in.firstHome && prevPrice <= houseCap && price > houseCap) {
            messages.add("Figyelem: A " + month + ". hónapban az ingatlan ára átlépi a 150M Ft-os CSOK Plusz plafont!");
        }
        if (in.sqm != null && in.sqm > 0) {
            double prevPer = prevPrice / in.sqm;
            double per = price / in.sqm;
            if (prevPer <= 1_500_000d && per > 1_500_000d) {
                messages.add("Figyelem: A " + month + ". hónapban a négyzetméterár átlépi az 1,5 M Ft/m²-es Wekerle+ plafont!");
            }
        }
        int prevYounger = Math.min(prevApplicant, prevPartner);
        int younger = Math.min(applicant, partner);
        if (prevYounger < 35 && younger >= 35) {
            messages.add("Figyelem: A " + month + ". hónapban a fiatalabb fél eléri a 35. évet, ezért a Babaváró már nem igényelhető!");
        }
        if (prevYounger < 41 && younger >= 41) {
            messages.add("Figyelem: A " + month + ". hónapban a fiatalabb fél eléri a 41. évet, ezért a CSOK Plusz már nem igényelhető!");
        }
        if ((prevApplicant <= 45 && applicant > 45) || (prevPartner <= 45 && partner > 45)) {
            messages.add("Figyelem: A " + month + ". hónapban valamelyik igénylő betölti a 46. évet, ezért a Wekerle Plusz már nem igényelhető!");
        }
        return messages;
    }

    private LoanRecommendationRequest toRequest(Inputs in, double price, double equity, int applicant, int partner) {
        return new LoanRecommendationRequest(
                in.propertyId,
                money(price),
                in.sqm,
                in.propertyType,
                in.newBuild,
                in.rural,
                in.energyRating,
                in.city,
                money(equity),
                money(in.income),
                money(in.debt),
                in.assumeMarried,
                in.married,
                applicant,
                partner,
                in.existingChildren,
                in.plannedChildren,
                in.firstHome,
                in.otherPropertyValue,
                in.termYears,
                BigDecimal.valueOf(in.marketRate));
    }

    private SubsidyContext context(Inputs in, double price, double equity, int applicant, int partner) {
        return SubsidyContext.from(toRequest(in, price, equity, applicant, partner));
    }

    private static BigDecimal loanAmount(RecommendedStrategy strategy) {
        return strategy.components().stream()
                .filter(c -> c.getLoanType() != LoanType.FALUSI_CSOK)
                .map(LoanComponentResult::getApprovedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static double rentAt(Inputs in, int month) {
        YearMonth when = YearMonth.from(in.asOf).plusMonths(month);
        if (!in.steps.isEmpty()) {
            return rentOn(in, when);
        }
        return in.rent * Math.pow(1.0 + in.rentInflation, month / 12.0);
    }

    /** Lease for a calendar month. Before the first step, falls back to the single rent amount. */
    private static double rentOn(Inputs in, YearMonth when) {
        double value = in.rent;
        for (RentScheduleStep step : in.steps) {
            if (!step.from.isAfter(when)) {
                value = step.rent;
            } else {
                break;
            }
        }
        return value;
    }

    /** Rent paid from the first step through the month before {@code asOf}. Utilities are excluded. */
    private static double rentAlreadyPaid(Inputs in) {
        if (in.steps.isEmpty()) return 0;
        YearMonth cursor = in.steps.get(0).from;
        YearMonth current = YearMonth.from(in.asOf);
        double sum = 0;
        int guard = 0;
        while (cursor.isBefore(current) && guard < 600) {
            sum += rentOn(in, cursor);
            cursor = cursor.plusMonths(1);
            guard++;
        }
        return sum;
    }

    private static double priceAt(Inputs in, int month) {
        return in.price0 * Math.pow(1.0 + in.appreciation, month / 12.0);
    }

    static String dateLabel(LocalDate asOf, int month) {
        if (month == 0) return "Azonnal (0. hónap)";
        LocalDate date = asOf.plusMonths(month);
        return date.getYear() + ". " + MONTHS[date.getMonthValue() - 1]
                + " (" + month + " hónap múlva)";
    }

    private static BigDecimal money(double value) {
        return BigDecimal.valueOf(Math.round(value));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private record RentScheduleStep(YearMonth from, double rent) {}

    private static final class Path {
        final double[] netWorth;
        final double[] outflow;
        final double[] interest;
        final double[] principal;

        Path(int horizon) {
            netWorth = new double[horizon + 1];
            outflow = new double[horizon + 1];
            interest = new double[horizon + 1];
            principal = new double[horizon + 1];
        }
    }

    /** Amortises every loan component the optimizer selected. */
    static final class LoanBook {
        double balance;
        private final List<Tranche> tranches = new ArrayList<>();

        static LoanBook open(RecommendedStrategy strategy) {
            LoanBook book = new LoanBook();
            for (LoanComponentResult component : strategy.components()) {
                if (component.getLoanType() == LoanType.FALUSI_CSOK) continue;
                if (component.getApprovedAmount() == null || component.getApprovedAmount().signum() <= 0) continue;
                book.tranches.add(Tranche.from(component));
                book.balance += component.getApprovedAmount().doubleValue();
            }
            return book;
        }

        Due due() {
            double payment = 0;
            double interest = 0;
            double principal = 0;
            for (Tranche tranche : tranches) {
                Slice slice = tranche.peek();
                payment += slice.payment;
                interest += slice.interest;
                principal += slice.principal;
            }
            return new Due(payment, interest, principal);
        }

        void step() {
            balance = 0;
            for (Tranche tranche : tranches) {
                tranche.step();
                balance += tranche.balance;
            }
        }

        record Due(double payment, double interest, double principal) {}

        private record Slice(double payment, double interest, double principal) {}

        private static final class Tranche {
            double balance;
            final double annualRate;
            final double annuity;
            final double principalInstalment;
            final int termMonths;
            final boolean babavaro;
            final boolean csok;
            int paid;

            static Tranche from(LoanComponentResult component) {
                Tranche tranche = new Tranche(
                        component.getApprovedAmount().doubleValue(),
                        component.getInterestRatePercent() == null ? 0 : component.getInterestRatePercent().doubleValue(),
                        component.getMonthlyPaymentFromYear2().doubleValue(),
                        component.getLoanType() == LoanType.BABAVARO
                                ? component.getApprovedAmount().doubleValue() / Math.max(1, component.getTermMonths())
                                : 0,
                        Math.max(1, component.getTermMonths()),
                        component.getLoanType() == LoanType.BABAVARO,
                        component.getLoanType() == LoanType.CSOK_PLUSZ);
                tranche.balance = component.getApprovedAmount().doubleValue();
                return tranche;
            }

            private Tranche(double balance, double annualRate, double annuity, double principalInstalment,
                            int termMonths, boolean babavaro, boolean csok) {
                this.balance = balance;
                this.annualRate = annualRate;
                this.annuity = annuity;
                this.principalInstalment = principalInstalment;
                this.termMonths = termMonths;
                this.babavaro = babavaro;
                this.csok = csok;
            }

            Slice peek() {
                if (balance <= 1 || paid >= termMonths) return new Slice(0, 0, 0);
                if (babavaro) {
                    double principal = Math.min(principalInstalment, balance);
                    double fee = balance * 0.005 / 12.0;
                    return new Slice(principal + fee, fee, principal);
                }
                double monthlyRate = annualRate / 100.0 / 12.0;
                if (csok && paid < 12) {
                    double interest = balance * monthlyRate;
                    return new Slice(interest, interest, 0);
                }
                double interest = balance * monthlyRate;
                double principal = Math.min(balance, Math.max(0, annuity - interest));
                return new Slice(interest + principal, interest, principal);
            }

            void step() {
                Slice slice = peek();
                balance = Math.max(0, balance - slice.principal);
                paid++;
            }
        }
    }

    private record Inputs(
            String propertyId,
            double rent,
            double rentUtil,
            double rentInflation,
            double userSavings,
            double partner,
            double monthly,
            double yield,
            double price0,
            double appreciation,
            double ownUtil,
            double maintenance,
            int applicantAge,
            int partnerAge,
            boolean assumeMarried,
            boolean married,
            int existingChildren,
            int plannedChildren,
            boolean firstHome,
            PropertyType propertyType,
            boolean newBuild,
            Integer sqm,
            boolean rural,
            String energyRating,
            String city,
            double income,
            double debt,
            int horizon,
            int maxWait,
            int termYears,
            double marketRate,
            BigDecimal otherPropertyValue,
            List<RentScheduleStep> steps,
            LocalDate asOf
    ) {
        static Inputs from(RentVsBuyRequest r) {
            RentVsBuyRequest in = r == null ? new RentVsBuyRequest(
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null,
                    null, null) : r;
            return new Inputs(
                    in.propertyId(),
                    nz(in.currentMonthlyRent()),
                    nz(in.currentMonthlyRentUtilities()),
                    in.annualRentInflationPercent() == null ? 0.05 : in.annualRentInflationPercent() / 100.0,
                    nz(in.userCurrentSavings()),
                    nz(in.partnerFixedContribution()),
                    nz(in.userMonthlySavingsContribution()),
                    in.annualSavingsYieldPercent() == null ? 0.06 : in.annualSavingsYieldPercent() / 100.0,
                    nz(in.currentPropertyPrice()),
                    in.annualPropertyAppreciationPercent() == null ? 0.045 : in.annualPropertyAppreciationPercent() / 100.0,
                    nz(in.ownedMonthlyUtilities()),
                    in.annualMaintenancePercent() == null ? 0.005 : in.annualMaintenancePercent() / 100.0,
                    in.applicantAge() == null ? 30 : in.applicantAge(),
                    in.partnerAge() == null ? 26 : in.partnerAge(),
                    Boolean.TRUE.equals(in.assumeMarriedAtPurchase()),
                    Boolean.TRUE.equals(in.isMarried()),
                    in.existingChildren() == null ? 0 : in.existingChildren(),
                    in.plannedChildren() == null ? 0 : in.plannedChildren(),
                    in.isFirstHome() == null || in.isFirstHome(),
                    in.propertyType() == null ? PropertyType.FLAT : in.propertyType(),
                    Boolean.TRUE.equals(in.isNewBuild()),
                    in.floorAreaSqm(),
                    Boolean.TRUE.equals(in.isPreferredRuralSettlement()),
                    in.energyRating(),
                    null,
                    nz(in.netMonthlyIncome()),
                    nz(in.existingMonthlyDebt()),
                    in.evaluationHorizonMonths() == null ? 180 : in.evaluationHorizonMonths(),
                    in.maxWaitMonthsToSimulate() == null ? 60 : in.maxWaitMonthsToSimulate(),
                    in.preferredTermYears() == null ? 25 : in.preferredTermYears(),
                    in.marketInterestRate() == null ? 6.75 : in.marketInterestRate().doubleValue(),
                    in.existingOtherPropertyValue(),
                    parseSteps(in.rentSteps()),
                    parseAsOf(in.asOfDate()));
        }

        private static List<RentScheduleStep> parseSteps(List<RentStep> raw) {
            if (raw == null || raw.isEmpty()) return List.of();
            List<RentScheduleStep> steps = new ArrayList<>();
            for (RentStep step : raw) {
                if (step == null || step.fromYearMonth() == null || step.monthlyRent() == null) continue;
                try {
                    steps.add(new RentScheduleStep(YearMonth.parse(step.fromYearMonth()), step.monthlyRent().doubleValue()));
                } catch (DateTimeParseException ignored) {
                    // Skip a step the user has not finished typing.
                }
            }
            steps.sort(Comparator.comparing(s -> s.from));
            return List.copyOf(steps);
        }

        private static LocalDate parseAsOf(String raw) {
            if (raw == null || raw.isBlank()) return LocalDate.now();
            try {
                return LocalDate.parse(raw);
            } catch (DateTimeParseException ex) {
                return LocalDate.now();
            }
        }

        private static double nz(BigDecimal value) {
            return value == null ? 0 : value.doubleValue();
        }
    }
}

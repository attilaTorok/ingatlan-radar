package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Purchase-timing result: the month that maximises terminal net worth,
 * cash-flow and break-even markers, and the chart series.
 */
public record RentVsBuyResult(
        Integer optimalPurchaseMonth,
        String optimalPurchaseDateLabel,
        String optimalExplanation,
        Integer immediateBuyBreakEvenMonth,
        Integer monthlyCashFlowParityMonth,
        Integer unrecoverableCostParityMonth,
        List<MonthlyPurchaseTimingPoint> timingComparisonSeries,
        List<MonthlyTrajectoryPoint> wealthTrajectories,
        List<CliffAlert> cliffAlerts,
        List<String> warnings,
        /** Lease paid from the first rent step up to, but not including, this month. */
        BigDecimal rentAlreadyPaid
) {}

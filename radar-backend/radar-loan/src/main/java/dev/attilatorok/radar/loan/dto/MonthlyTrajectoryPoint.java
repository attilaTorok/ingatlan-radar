package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;

/** Net worth and housing outflow at one month for the three compared paths. */
public record MonthlyTrajectoryPoint(
        int month,
        BigDecimal rentOnlyNetWorth,
        BigDecimal buyNowNetWorth,
        BigDecimal buyOptimalNetWorth,
        BigDecimal rentOnlyMonthlyOutflow,
        BigDecimal buyNowMonthlyOutflow,
        BigDecimal buyOptimalMonthlyOutflow,
        /** Interest (and Babaváró guarantee fee) on the buy-now mortgage. This money is spent. */
        BigDecimal buyNowInterest,
        /** Principal repaid on the buy-now mortgage. This becomes home equity. */
        BigDecimal buyNowPrincipal,
        /** Lease paid from month 0 through this month. Utilities are not included. */
        BigDecimal cumulativeRentPaid,
        /** Interest, maintenance, transfer tax and legal fees from month 0. Principal is not included. */
        BigDecimal cumulativeOwnershipSunk,
        /** Principal repaid from month 0. This is kept, not lost. */
        BigDecimal cumulativePrincipalPaid
) {}

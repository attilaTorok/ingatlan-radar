package dev.attilatorok.radar.loan.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Input payload for creating or calculating a loan scenario.
 *
 * @param name                    User label, e.g. "80M ház – CSOK + Babaváró".
 * @param propertyPrice           Purchase price of the property (HUF).
 * @param ownContribution         Buyer's cash contribution (HUF).
 * @param netMonthlyIncome        Net monthly household income (HUF) – used for JTM/DSTI check.
 * @param notes                   Optional free-text notes.
 * @param components              List of selected loan products and their parameters.
 * @param includeRenovationCosts  When {@code true}, adds 10 % renovation cost and 4 % property
 *                                transfer tax to the total acquisition cost breakdown.
 */
public record LoanScenarioRequest(
        String name,
        BigDecimal propertyPrice,
        BigDecimal ownContribution,
        BigDecimal netMonthlyIncome,
        String notes,
        List<LoanComponentRequest> components,
        boolean includeRenovationCosts
) {}


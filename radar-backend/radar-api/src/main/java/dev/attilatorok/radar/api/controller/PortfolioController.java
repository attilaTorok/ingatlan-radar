package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.api.dto.PropertyLoanRequest;
import dev.attilatorok.radar.api.dto.PropertyLoanResult;
import dev.attilatorok.radar.api.service.PortfolioCalculationService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Portfolio calculation API – combines savings projection with loan planning.
 *
 * <pre>
 *   POST /api/portfolio/calculate
 * </pre>
 *
 * <p>Send the target date, property price, bond/fee flags, loan selection, and
 * optionally the employer bonus flag.  The response tells you:
 * <ul>
 *   <li>How much money you will have at the target date (savings projection).</li>
 *   <li>Which loans are applied, in what amounts, and at what cost.</li>
 *   <li>Monthly payment + total repayment, adjusted for child forgiveness and the
 *       employer housing bonus.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/portfolio")
@RequiredArgsConstructor
public class PortfolioController {

    private final PortfolioCalculationService service;

    /**
     * Calculates the full property affordability picture for a given date.
     *
     * <p>Example (OtthonStart only, no employer bonus):
     * <pre>
     * {
     *   "targetYearMonth": "2027-07",
     *   "propertyPrice": 80000000,
     *   "includeBondInterest": true,
     *   "ignoreBondFees": false,
     *   "applyEmployerBonus": false,
     *   "netMonthlyIncome": 900000,
     *   "loans": [
     *     { "loanType": "OTTHON_START", "termYears": 25 }
     *   ]
     * }
     * </pre>
     */
    @PostMapping("/calculate")
    public ResponseEntity<ApiResponse<PropertyLoanResult>> calculate(
            @RequestBody PropertyLoanRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.calculate(request)));
    }
}


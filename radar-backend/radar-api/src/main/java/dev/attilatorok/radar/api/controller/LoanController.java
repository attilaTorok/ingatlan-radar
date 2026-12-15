package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.api.service.LoanPrefillService;
import dev.attilatorok.radar.loan.dto.LoanDefaults;
import dev.attilatorok.radar.loan.dto.LoanRecommendationRequest;
import dev.attilatorok.radar.loan.dto.LoanRecommendationResult;
import dev.attilatorok.radar.loan.dto.LoanScenarioRequest;
import dev.attilatorok.radar.loan.dto.LoanScenarioResult;
import dev.attilatorok.radar.loan.dto.LoanTypeInfo;
import dev.attilatorok.radar.loan.dto.RentVsBuyRequest;
import dev.attilatorok.radar.loan.dto.RentVsBuyResult;
import dev.attilatorok.radar.loan.service.LoanCalculatorService;
import dev.attilatorok.radar.loan.service.LoanOptimizerService;
import dev.attilatorok.radar.loan.service.RentVsBuyService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Loan calculation API – fully stateless, nothing is persisted.
 *
 * <pre>
 *   GET  /api/loan/types         – available loan types
 *   GET  /api/loan/defaults      – savings profile prefill
 *   POST /api/loan/calculate     – manual scenario
 *   POST /api/loan/recommend     – ranked financing mixes
 *   POST /api/loan/rent-vs-buy   – purchase-timing simulation
 * </pre>
 */
@RestController
@RequestMapping("/api/loan")
@RequiredArgsConstructor
public class LoanController {

    private final LoanCalculatorService service;
    private final LoanOptimizerService optimizer;
    private final RentVsBuyService rentVsBuy;
    private final LoanPrefillService prefill;

    /**
     * Returns all available loan types with their statutory parameters.
     * The UI uses this to build the loan-selection panel before a calculation.
     */
    @GetMapping("/types")
    public ResponseEntity<ApiResponse<List<LoanTypeInfo>>> getTypes() {
        return ResponseEntity.ok(ApiResponse.ok(service.getLoanTypes()));
    }

    /**
     * Calculates a loan scenario and returns the full result.
     * Nothing is stored – call this as many times as needed during a session.
     *
     * <p>Typical request: property price + own contribution + net monthly income
     * + one or more selected loan types with their parameters.</p>
     */
    @PostMapping("/calculate")
    public ResponseEntity<ApiResponse<LoanScenarioResult>> calculate(
            @RequestBody LoanScenarioRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.calculate(request)));
    }

    /** Household and savings numbers the loan screens show before the user edits anything. */
    @GetMapping("/defaults")
    public ResponseEntity<ApiResponse<LoanDefaults>> defaults() {
        return ResponseEntity.ok(ApiResponse.ok(prefill.defaults()));
    }

    /** Ranked legal mixes. Omitted personal fields come from the savings profile. */
    @PostMapping("/recommend")
    public ResponseEntity<ApiResponse<LoanRecommendationResult>> recommend(
            @RequestBody LoanRecommendationRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                optimizer.recommend(prefill.fillRecommend(request), true)));
    }

    /** Month-by-month rent versus buy. Omitted savings fields come from the profile. */
    @PostMapping("/rent-vs-buy")
    public ResponseEntity<ApiResponse<RentVsBuyResult>> rentVsBuy(
            @RequestBody RentVsBuyRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                rentVsBuy.simulate(prefill.fillRentVsBuy(request))));
    }
}

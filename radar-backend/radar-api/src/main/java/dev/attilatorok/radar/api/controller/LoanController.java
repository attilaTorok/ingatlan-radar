package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.loan.dto.LoanScenarioRequest;
import dev.attilatorok.radar.loan.dto.LoanScenarioResult;
import dev.attilatorok.radar.loan.dto.LoanTypeInfo;
import dev.attilatorok.radar.loan.service.LoanCalculatorService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Loan calculation API – fully stateless, nothing is persisted.
 *
 * <pre>
 *   GET  /api/loan/types       – all available loan types with their metadata
 *   POST /api/loan/calculate   – calculate a scenario on the fly
 * </pre>
 */
@RestController
@RequestMapping("/api/loan")
@RequiredArgsConstructor
public class LoanController {

    private final LoanCalculatorService service;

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
}

package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.api.dto.LoanProfileRequest;
import dev.attilatorok.radar.api.dto.LoanProfileResponse;
import dev.attilatorok.radar.api.service.LoanProfileService;
import dev.attilatorok.radar.loan.dto.LoanScenarioRequest;
import dev.attilatorok.radar.loan.dto.LoanScenarioResult;
import dev.attilatorok.radar.loan.dto.LoanTypeInfo;
import dev.attilatorok.radar.loan.service.LoanCalculatorService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Loan API.
 *
 * <pre>
 *   GET    /api/loan/types             – all available loan types with their metadata
 *   POST   /api/loan/calculate         – stateless scenario calculation
 *
 *   GET    /api/loan/profiles          – list all saved profiles
 *   POST   /api/loan/profiles          – create a new profile
 *   PUT    /api/loan/profiles/{id}     – update (replace) an existing profile
 *   DELETE /api/loan/profiles/{id}     – delete a profile
 * </pre>
 */
@RestController
@RequestMapping("/api/loan")
@RequiredArgsConstructor
public class LoanController {

    private final LoanCalculatorService calculatorService;
    private final LoanProfileService    profileService;

    // ── Calculation (stateless) ───────────────────────────────────────────────

    @GetMapping("/types")
    public ResponseEntity<ApiResponse<List<LoanTypeInfo>>> getTypes() {
        return ResponseEntity.ok(ApiResponse.ok(calculatorService.getLoanTypes()));
    }

    @PostMapping("/calculate")
    public ResponseEntity<ApiResponse<LoanScenarioResult>> calculate(
            @RequestBody LoanScenarioRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(calculatorService.calculate(request)));
    }

    // ── Saved profiles ────────────────────────────────────────────────────────

    @GetMapping("/profiles")
    public ResponseEntity<ApiResponse<List<LoanProfileResponse>>> getProfiles() {
        return ResponseEntity.ok(ApiResponse.ok(profileService.getAll()));
    }

    @PostMapping("/profiles")
    public ResponseEntity<ApiResponse<LoanProfileResponse>> createProfile(
            @RequestBody LoanProfileRequest request) {
        LoanProfileResponse created = profileService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @PutMapping("/profiles/{id}")
    public ResponseEntity<ApiResponse<LoanProfileResponse>> updateProfile(
            @PathVariable Long id,
            @RequestBody LoanProfileRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(profileService.update(id, request)));
    }

    @DeleteMapping("/profiles/{id}")
    public ResponseEntity<Void> deleteProfile(@PathVariable Long id) {
        profileService.delete(id);
        return ResponseEntity.noContent().build();
    }
}

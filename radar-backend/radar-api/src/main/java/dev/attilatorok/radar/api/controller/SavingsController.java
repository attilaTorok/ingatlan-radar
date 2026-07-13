package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.savings.dto.*;
import dev.attilatorok.radar.savings.entity.SavingsProfile;
import dev.attilatorok.radar.savings.service.SavingsService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/savings")
@RequiredArgsConstructor
public class SavingsController {

    private final SavingsService service;

    // ── Savings Profile ───────────────────────────────────────────────────────

    /** Returns the current savings profile (baseline + monthly/lump-sum amounts). */
    @GetMapping("/profile")
    public ResponseEntity<ApiResponse<SavingsProfile>> getProfile() {
        return ResponseEntity.ok(ApiResponse.ok(service.getProfile()));
    }

    /** Updates (upserts) the savings profile. */
    @PutMapping("/profile")
    public ResponseEntity<ApiResponse<SavingsProfile>> saveProfile(
            @RequestBody SavingsProfileRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.saveProfile(request)));
    }

    // ── Savings Projection ────────────────────────────────────────────────────

    /**
     * Projects total liquid savings at the given target date.
     *
     * <p>Example request body:
     * <pre>{"targetYearMonth":"2027-07","includeBondInterest":true,"ignoreFees":false}</pre>
     */
    @PostMapping("/projection")
    public ResponseEntity<ApiResponse<SavingsProjectionResult>> project(
            @RequestBody SavingsProjectionRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.projectSavings(request)));
    }

    // ── Bond portfolio ────────────────────────────────────────────────────────

    /**
     * Returns all bond holdings enriched with interest / fee calculations for
     * a given date, plus portfolio-level totals.
     *
     * <p>Example: {@code GET /api/savings/bonds?date=2027-07-01}<br>
     * Omit {@code date} to use today.</p>
     */
    @GetMapping("/bonds")
    public ResponseEntity<ApiResponse<BondPortfolioResponse>> getAll(
            @RequestParam(required = false) String date) {
        LocalDate queryDate = date != null ? LocalDate.parse(date) : LocalDate.now();
        return ResponseEntity.ok(ApiResponse.ok(service.getPortfolio(queryDate)));
    }

    /** Creates a new bond holding. */
    @PostMapping("/bonds")
    public ResponseEntity<ApiResponse<BondCalculationResult>> save(
            @RequestBody SavingsBondRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.save(request)));
    }

    @DeleteMapping("/bonds/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}

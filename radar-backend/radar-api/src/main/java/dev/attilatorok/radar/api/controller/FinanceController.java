package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.finance.entity.MonthlySnapshot;
import dev.attilatorok.radar.finance.service.FinanceService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class FinanceController {

    private final FinanceService service;

    @GetMapping("/snapshots")
    public ResponseEntity<ApiResponse<List<MonthlySnapshot>>> getAll() {
        return ResponseEntity.ok(ApiResponse.ok(service.getAll()));
    }

    @PostMapping("/snapshots")
    public ResponseEntity<ApiResponse<MonthlySnapshot>> save(@RequestBody MonthlySnapshot snapshot) {
        return ResponseEntity.ok(ApiResponse.ok(service.save(snapshot)));
    }

    @DeleteMapping("/snapshots/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    /** Returns an in-memory projection for the next {@code months} months. */
    @GetMapping("/projection")
    public ResponseEntity<ApiResponse<List<MonthlySnapshot>>> project(
            @RequestParam(defaultValue = "12") int months) {
        return ResponseEntity.ok(ApiResponse.ok(service.project(months)));
    }
}


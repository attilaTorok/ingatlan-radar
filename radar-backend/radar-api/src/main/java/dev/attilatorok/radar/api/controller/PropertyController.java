package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.property.entity.ListingStatus;
import dev.attilatorok.radar.property.entity.PropertyListing;
import dev.attilatorok.radar.property.service.PropertyService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/properties")
@RequiredArgsConstructor
public class PropertyController {

    private final PropertyService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<PropertyListing>>> getActive() {
        return ResponseEntity.ok(ApiResponse.ok(service.getActive()));
    }

    @GetMapping("/highlighted")
    public ResponseEntity<ApiResponse<List<PropertyListing>>> getHighlighted() {
        return ResponseEntity.ok(ApiResponse.ok(service.getHighlighted()));
    }

    @GetMapping("/discarded")
    public ResponseEntity<ApiResponse<List<PropertyListing>>> getDiscarded() {
        return ResponseEntity.ok(ApiResponse.ok(service.getDiscarded()));
    }

    @GetMapping("/counts")
    public ResponseEntity<ApiResponse<Map<String, Long>>> getCounts() {
        return ResponseEntity.ok(ApiResponse.ok(Map.of(
                "active",      service.countActive(),
                "highlighted", service.countHighlighted(),
                "discarded",   service.countDiscarded()
        )));
    }

    /**
     * Returns an alphabetically sorted, deduplicated list of settlements (városok / falvak)
     * extracted from all stored property locations.
     * Used by the UI to populate the settlement filter pills.
     */
    @GetMapping("/settlements")
    public ResponseEntity<ApiResponse<List<String>>> getSettlements() {
        return ResponseEntity.ok(ApiResponse.ok(service.getSettlements()));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<PropertyListing>> setStatus(
            @PathVariable String id,
            @RequestParam(required = false) String status) {

        ListingStatus ls = status == null ? null : ListingStatus.valueOf(status.toUpperCase());
        return ResponseEntity.ok(ApiResponse.ok(service.setStatus(id, ls)));
    }

    /**
     * Saves or clears free-text notes for a listing.
     * Body: {@code { "notes": "..." }} — pass {@code null} or omit to clear.
     */
    @PatchMapping("/{id}/notes")
    public ResponseEntity<ApiResponse<PropertyListing>> setNotes(
            @PathVariable String id,
            @RequestBody(required = false) java.util.Map<String, String> body) {

        String notes = body != null ? body.get("notes") : null;
        return ResponseEntity.ok(ApiResponse.ok(service.setNotes(id, notes)));
    }
}


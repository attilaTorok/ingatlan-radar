package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.property.service.ScraperStagingImporter.SyncResult;
import dev.attilatorok.radar.scrapercontrol.ScraperConfigService;
import dev.attilatorok.radar.scrapercontrol.ScraperConfigService.ConfigEntry;
import dev.attilatorok.radar.scrapercontrol.ScraperRunService;
import dev.attilatorok.radar.scrapercontrol.ScraperRunService.RunStatus;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Scraper administration API.
 *
 * <pre>
 *   GET  /api/scraper/config        – entries of scraper.properties (key, value, description)
 *   PUT  /api/scraper/config        – update values: { "key": "value", ... }
 *   GET  /api/scraper/status?since= – run state + log lines from line number {@code since}
 *   POST /api/scraper/run           – start a scraper run (imports automatically when done)
 *   POST /api/scraper/stop          – terminate the running scraper
 *   POST /api/scraper/import        – import pending staging data without scraping
 * </pre>
 */
@RestController
@RequestMapping("/api/scraper")
@RequiredArgsConstructor
public class ScraperController {

    private final ScraperConfigService configService;
    private final ScraperRunService    runService;

    @GetMapping("/config")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConfig() {
        return ResponseEntity.ok(ApiResponse.ok(configPayload(configService.read())));
    }

    @PutMapping("/config")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateConfig(@RequestBody Map<String, String> changes) {
        return ResponseEntity.ok(ApiResponse.ok(configPayload(configService.update(changes))));
    }

    @GetMapping("/status")
    public ResponseEntity<ApiResponse<RunStatus>> status(@RequestParam(defaultValue = "0") int since) {
        return ResponseEntity.ok(ApiResponse.ok(runService.status(since)));
    }

    @PostMapping("/run")
    public ResponseEntity<ApiResponse<RunStatus>> run() {
        return ResponseEntity.ok(ApiResponse.ok(runService.start()));
    }

    @PostMapping("/stop")
    public ResponseEntity<ApiResponse<RunStatus>> stop() {
        return ResponseEntity.ok(ApiResponse.ok(runService.stop()));
    }

    @PostMapping("/import")
    public ResponseEntity<ApiResponse<SyncResult>> importNow() {
        return ResponseEntity.ok(ApiResponse.ok(runService.importNow()));
    }

    private Map<String, Object> configPayload(List<ConfigEntry> entries) {
        return Map.of("file", configService.getConfigFile().toString(), "entries", entries);
    }
}

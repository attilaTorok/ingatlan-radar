package dev.attilatorok.radar.api.controller;

import dev.attilatorok.radar.api.news.RssArticle;
import dev.attilatorok.radar.api.news.RssFeedSource;
import dev.attilatorok.radar.api.news.RssFetchService;
import dev.attilatorok.radar.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Housing-news RSS feed API.
 *
 * <pre>
 *   GET  /api/news            – latest 100 articles across all sources
 *   GET  /api/news/sources    – configured feed sources with last-checked timestamp
 *   POST /api/news/fetch      – manually trigger an incremental fetch of all enabled feeds
 * </pre>
 */
@RestController
@RequestMapping("/api/news")
@RequiredArgsConstructor
public class NewsController {

    private final RssFetchService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<RssArticle>>> getLatest() {
        return ResponseEntity.ok(ApiResponse.ok(service.getLatest()));
    }

    @GetMapping("/sources")
    public ResponseEntity<ApiResponse<List<RssFeedSource>>> getSources() {
        return ResponseEntity.ok(ApiResponse.ok(service.getSources()));
    }

    /** Manual refresh – returns the number of newly imported articles. */
    @PostMapping("/fetch")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> fetch() {
        int count = service.fetchAll();
        return ResponseEntity.ok(ApiResponse.ok(Map.of("newArticles", count)));
    }
}


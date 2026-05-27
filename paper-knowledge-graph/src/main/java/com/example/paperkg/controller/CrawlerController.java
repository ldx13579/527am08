package com.example.paperkg.controller;

import com.example.paperkg.dto.CrawlStatus;
import com.example.paperkg.service.DblpCrawlerService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/crawler")
public class CrawlerController {

    private final DblpCrawlerService crawlerService;

    public CrawlerController(DblpCrawlerService crawlerService) {
        this.crawlerService = crawlerService;
    }

    @PostMapping("/crawl")
    public ResponseEntity<Map<String, Object>> triggerCrawl(
            @RequestParam(defaultValue = "conf/acl,conf/emnlp,conf/naacl") String venues,
            @RequestParam(defaultValue = "2024,2025,2026") String years) {

        List<String> venueList = Arrays.asList(venues.split(","));
        List<Integer> yearList = Arrays.stream(years.split(","))
                .map(Integer::parseInt)
                .toList();

        CrawlStatus status = crawlerService.submitCrawl(venueList, yearList);

        return ResponseEntity.accepted().body(Map.of(
                "taskId", status.getTaskId(),
                "state", status.getState().name(),
                "totalVenues", status.getTotalVenues()
        ));
    }

    @PostMapping("/enrich-citations")
    public ResponseEntity<Map<String, Object>> enrichCitations() {
        CrawlStatus status = crawlerService.submitEnrichCitations();
        return ResponseEntity.accepted().body(Map.of(
                "taskId", status.getTaskId(),
                "state", status.getState().name()
        ));
    }

    @PostMapping("/synthetic-citations")
    public ResponseEntity<Map<String, String>> generateSyntheticCitations() {
        crawlerService.generateSyntheticCitations();
        return ResponseEntity.ok(Map.of("status", "synthetic citations generated"));
    }

    @GetMapping("/status/{taskId}")
    public ResponseEntity<Map<String, Object>> getStatus(@PathVariable String taskId) {
        CrawlStatus status = crawlerService.getStatus(taskId);
        if (status == null) {
            return ResponseEntity.notFound().build();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("taskId", status.getTaskId());
        body.put("state", status.getState().name());
        body.put("startTime", status.getStartTime().toString());
        body.put("endTime", status.getEndTime() != null ? status.getEndTime().toString() : null);
        body.put("completedVenues", status.getCompletedVenues());
        body.put("totalVenues", status.getTotalVenues());
        body.put("totalPapers", status.getTotalPapers());
        body.put("errorMessage", status.getErrorMessage());
        body.put("venueStatus", status.getVenueStatus());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/status")
    public ResponseEntity<List<Map<String, Object>>> getAllStatuses() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (CrawlStatus status : crawlerService.getAllStatuses()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("taskId", status.getTaskId());
            item.put("state", status.getState().name());
            item.put("completedVenues", status.getCompletedVenues());
            item.put("totalVenues", status.getTotalVenues());
            item.put("totalPapers", status.getTotalPapers());
            item.put("startTime", status.getStartTime().toString());
            result.add(item);
        }
        return ResponseEntity.ok(result);
    }
}

package com.example.paperkg.crawler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.*;

@Component
public class DblpClient {

    private static final Logger log = LoggerFactory.getLogger(DblpClient.class);

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final long rateLimitMs;

    public DblpClient(@Value("${crawler.dblp.base-url:https://dblp.org}") String baseUrl,
                      @Value("${crawler.dblp.rate-limit-ms:1000}") long rateLimitMs) {
        this.webClient = WebClient.builder()
                .baseUrl(baseUrl)
                .build();
        this.objectMapper = new ObjectMapper();
        this.rateLimitMs = rateLimitMs;
    }

    public List<Map<String, Object>> fetchPapers(String venueKey, int year) {
        List<Map<String, Object>> allPapers = new ArrayList<>();
        int offset = 0;
        int pageSize = 1000;
        int total = Integer.MAX_VALUE;

        while (offset < total) {
            String query = String.format("venue:%s: year:%d:", venueKey, year);

            try {
                String response = webClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/search/publ/api")
                                .queryParam("q", query)
                                .queryParam("format", "json")
                                .queryParam("h", pageSize)
                                .queryParam("f", offset)
                                .build())
                        .retrieve()
                        .bodyToMono(String.class)
                        .timeout(Duration.ofSeconds(30))
                        .block();

                if (response == null) break;

                JsonNode root = objectMapper.readTree(response);
                JsonNode result = root.path("result");
                JsonNode hits = result.path("hits");

                total = hits.path("@total").asInt(0);
                JsonNode hitArray = hits.path("hit");

                if (!hitArray.isArray() || hitArray.isEmpty()) break;

                for (JsonNode hit : hitArray) {
                    JsonNode info = hit.path("info");
                    Map<String, Object> paper = parsePaperInfo(info);
                    if (paper != null) {
                        allPapers.add(paper);
                    }
                }

                offset += pageSize;
                Thread.sleep(rateLimitMs);

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Error fetching DBLP data for {}/{} at offset {}: {}",
                        venueKey, year, offset, e.getMessage());
                break;
            }
        }

        log.info("Fetched {} papers for {}/{}", allPapers.size(), venueKey, year);
        return allPapers;
    }

    private Map<String, Object> parsePaperInfo(JsonNode info) {
        if (info.isMissingNode()) return null;

        Map<String, Object> paper = new HashMap<>();
        paper.put("key", info.path("key").asText(null));
        paper.put("title", info.path("title").asText(null));
        paper.put("year", info.path("year").asInt(0));
        paper.put("doi", info.path("doi").asText(null));
        paper.put("venue", info.path("venue").asText(null));

        List<Map<String, String>> authors = new ArrayList<>();
        JsonNode authorsNode = info.path("authors").path("author");
        if (authorsNode.isArray()) {
            for (JsonNode authorNode : authorsNode) {
                Map<String, String> author = new HashMap<>();
                if (authorNode.isObject()) {
                    author.put("name", authorNode.path("text").asText());
                    author.put("pid", authorNode.path("@pid").asText(null));
                } else {
                    author.put("name", authorNode.asText());
                }
                authors.add(author);
            }
        } else if (authorsNode.isObject()) {
            Map<String, String> author = new HashMap<>();
            author.put("name", authorsNode.path("text").asText());
            author.put("pid", authorsNode.path("@pid").asText(null));
            authors.add(author);
        }
        paper.put("authors", authors);

        return paper;
    }
}

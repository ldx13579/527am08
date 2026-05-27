package com.example.paperkg.crawler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Component
public class SemanticScholarClient {

    private static final Logger log = LoggerFactory.getLogger(SemanticScholarClient.class);

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final Semaphore rateLimiter;
    private final ScheduledExecutorService scheduler;
    private final int rateLimit;

    public record CitationRef(String s2Id, String title) {}

    public SemanticScholarClient(
            @Value("${crawler.semantic-scholar.base-url:https://api.semanticscholar.org/graph/v1}") String baseUrl,
            @Value("${crawler.semantic-scholar.api-key:}") String apiKey,
            @Value("${crawler.semantic-scholar.rate-limit-per-5min:100}") int rateLimit,
            @Value("${crawler.semantic-scholar.enabled:true}") boolean enabled) {
        this.enabled = enabled;
        this.rateLimit = rateLimit;
        this.objectMapper = new ObjectMapper();
        int initialPermits = Math.min(rateLimit, 10);
        this.rateLimiter = new Semaphore(initialPermits);
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "s2-rate-reset");
            t.setDaemon(true);
            return t;
        });

        WebClient.Builder builder = WebClient.builder().baseUrl(baseUrl);
        if (apiKey != null && !apiKey.isBlank()) {
            builder.defaultHeader("x-api-key", apiKey);
        }
        this.webClient = builder.build();

        scheduler.scheduleAtFixedRate(() -> {
            int available = rateLimiter.availablePermits();
            if (available < rateLimit) {
                rateLimiter.release(rateLimit - available);
            }
        }, 5, 5, TimeUnit.MINUTES);
    }

    /**
     * Looks up a paper by title, returns its Semantic Scholar ID (for mapping storage).
     * Returns null if not found.
     */
    public String resolveS2Id(String paperTitle) {
        if (!enabled || paperTitle == null || paperTitle.isBlank()) return null;

        try {
            rateLimiter.acquire();

            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/paper/search")
                            .queryParam("query", paperTitle)
                            .queryParam("limit", 1)
                            .queryParam("fields", "paperId,title")
                            .build())
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(15))
                    .block();

            if (response == null) return null;

            JsonNode root = objectMapper.readTree(response);
            JsonNode data = root.path("data");
            if (!data.isArray() || data.isEmpty()) return null;

            String returnedTitle = data.get(0).path("title").asText("");
            String s2Id = data.get(0).path("paperId").asText(null);

            if (s2Id != null && isFuzzyMatch(paperTitle, returnedTitle)) {
                return s2Id;
            }
            return null;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("S2 ID resolve failed for '{}': {}", paperTitle, e.getMessage());
            return null;
        }
    }

    /**
     * Fetches references for a paper given its title.
     * Returns a list of CitationRef (s2Id + title) for each cited paper,
     * enabling both ID-based lookup and fuzzy title matching.
     */
    public List<CitationRef> fetchCitations(String paperTitle) {
        if (!enabled || paperTitle == null || paperTitle.isBlank()) return List.of();

        List<CitationRef> citations = new ArrayList<>();
        try {
            rateLimiter.acquire();

            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/paper/search")
                            .queryParam("query", paperTitle)
                            .queryParam("limit", 1)
                            .queryParam("fields", "paperId,title")
                            .build())
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(15))
                    .block();

            if (response == null) return citations;

            JsonNode root = objectMapper.readTree(response);
            JsonNode data = root.path("data");
            if (!data.isArray() || data.isEmpty()) return citations;

            String s2PaperId = data.get(0).path("paperId").asText(null);
            if (s2PaperId == null) return citations;

            rateLimiter.acquire();

            String refsResponse = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/paper/{paperId}/references")
                            .queryParam("fields", "paperId,title")
                            .queryParam("limit", 50)
                            .build(s2PaperId))
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(15))
                    .block();

            if (refsResponse == null) return citations;

            JsonNode refsRoot = objectMapper.readTree(refsResponse);
            JsonNode refsData = refsRoot.path("data");
            if (refsData.isArray()) {
                for (JsonNode ref : refsData) {
                    JsonNode citedPaper = ref.path("citedPaper");
                    String refId = citedPaper.path("paperId").asText(null);
                    String refTitle = citedPaper.path("title").asText(null);
                    if (refId != null) {
                        citations.add(new CitationRef(refId, refTitle));
                    }
                }
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("Semantic Scholar lookup failed for '{}': {}", paperTitle, e.getMessage());
        }

        return citations;
    }

    /**
     * Fuzzy title matching: normalize both strings, check if one contains the other
     * or if Jaccard similarity on word sets exceeds 0.7.
     */
    public static boolean isFuzzyMatch(String title1, String title2) {
        if (title1 == null || title2 == null) return false;
        String norm1 = normalize(title1);
        String norm2 = normalize(title2);

        if (norm1.equals(norm2)) return true;
        if (norm1.contains(norm2) || norm2.contains(norm1)) return true;

        Set<String> words1 = Set.of(norm1.split("\\s+"));
        Set<String> words2 = Set.of(norm2.split("\\s+"));
        long intersection = words1.stream().filter(words2::contains).count();
        long union = words1.size() + words2.size() - intersection;
        return union > 0 && (double) intersection / union >= 0.7;
    }

    private static String normalize(String title) {
        return title.toLowerCase()
                .replaceAll("[^a-z0-9\\s]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }
}

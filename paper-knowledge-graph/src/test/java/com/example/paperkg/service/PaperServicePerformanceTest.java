package com.example.paperkg.service;

import com.example.paperkg.dto.CitationNetworkDTO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PaperServicePerformanceTest {

    @Container
    @ServiceConnection
    static Neo4jContainer<?> neo4jContainer = new Neo4jContainer<>("neo4j:5.18-community")
            .withoutAuthentication();

    @Autowired
    private PaperService paperService;

    @Autowired
    private Neo4jClient neo4jClient;

    @BeforeAll
    void seedGraph() {
        neo4jClient.query("CREATE INDEX paper_paperId_idx IF NOT EXISTS FOR (p:Paper) ON (p.paperId)").run();
        neo4jClient.query("CREATE INDEX paper_year_idx IF NOT EXISTS FOR (p:Paper) ON (p.year)").run();

        // Create 500 papers across 3 years
        neo4jClient.query(
                "UNWIND range(1, 150) AS i " +
                "CREATE (:Paper {paperId: 'p2024-' + toString(i), title: 'Paper 2024 #' + toString(i), year: 2024})"
        ).run();

        neo4jClient.query(
                "UNWIND range(1, 175) AS i " +
                "CREATE (:Paper {paperId: 'p2025-' + toString(i), title: 'Paper 2025 #' + toString(i), year: 2025})"
        ).run();

        neo4jClient.query(
                "UNWIND range(1, 175) AS i " +
                "CREATE (:Paper {paperId: 'p2026-' + toString(i), title: 'Paper 2026 #' + toString(i), year: 2026})"
        ).run();

        // Create citation edges: 2025 papers cite 2024 papers (depth 1)
        neo4jClient.query(
                "MATCH (citing:Paper) WHERE citing.year = 2025 " +
                "WITH citing " +
                "MATCH (cited:Paper) WHERE cited.year = 2024 AND rand() < 0.03 " +
                "WITH citing, cited LIMIT 4 " +
                "CREATE (citing)-[:CITES]->(cited)"
        ).run();

        // Create citation edges: 2026 papers cite 2025 papers (depth 2 from 2026)
        neo4jClient.query(
                "MATCH (citing:Paper) WHERE citing.year = 2026 " +
                "WITH citing " +
                "MATCH (cited:Paper) WHERE cited.year = 2025 AND rand() < 0.03 " +
                "WITH citing, cited LIMIT 4 " +
                "CREATE (citing)-[:CITES]->(cited)"
        ).run();

        // Create some direct depth-2 chains: 2026 -> 2025 -> 2024
        neo4jClient.query(
                "MATCH (a:Paper {paperId: 'p2026-1'}), (b:Paper {paperId: 'p2025-1'}), (c:Paper {paperId: 'p2024-1'}) " +
                "MERGE (a)-[:CITES]->(b) " +
                "MERGE (b)-[:CITES]->(c)"
        ).run();

        neo4jClient.query(
                "MATCH (a:Paper {paperId: 'p2026-2'}), (b:Paper {paperId: 'p2025-2'}), (c:Paper {paperId: 'p2024-2'}) " +
                "MERGE (a)-[:CITES]->(b) " +
                "MERGE (b)-[:CITES]->(c)"
        ).run();

        // Create venues and author links for realism
        neo4jClient.query(
                "CREATE (v:Venue {name: 'ACL', type: 'CONFERENCE'}) " +
                "WITH v " +
                "MATCH (p:Paper) WHERE p.year = 2024 " +
                "CREATE (p)-[:PUBLISHED_AT]->(v)"
        ).run();
    }

    @Test
    void citationNetworkDepth2_shouldCompleteWithin100ms() {
        // Warm-up: JIT compilation, Neo4j query cache, connection pool
        for (int i = 0; i < 10; i++) {
            paperService.getCitationNetwork("p2026-1", 2);
        }

        // Measure performance over 100 iterations
        int iterations = 100;
        long start = System.nanoTime();

        for (int i = 0; i < iterations; i++) {
            CitationNetworkDTO result = paperService.getCitationNetwork("p2026-1", 2);
            assertNotNull(result);
        }

        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        double avgMs = (double) elapsedMs / iterations;

        System.out.printf("Depth-2 citation network: avg=%.2fms, total=%dms over %d iterations%n",
                avgMs, elapsedMs, iterations);

        assertTrue(avgMs < 100.0,
                String.format("Average query time %.2fms exceeds 100ms threshold", avgMs));
    }

    @Test
    void citationNetworkDepth2_shouldReturnCorrectStructure() {
        CitationNetworkDTO result = paperService.getCitationNetwork("p2026-1", 2);

        assertNotNull(result);
        assertNotNull(result.root());
        assertEquals("p2026-1", result.root().paperId());
        assertFalse(result.nodes().isEmpty());
        assertFalse(result.edges().isEmpty());
        assertTrue(result.maxDepthReached() >= 1);
        assertTrue(result.maxDepthReached() <= 2);
    }

    @Test
    void citationNetworkDepth1_shouldOnlyReturnDirectCitations() {
        CitationNetworkDTO result = paperService.getCitationNetwork("p2026-1", 1);

        assertNotNull(result);
        assertTrue(result.nodes().stream().allMatch(n -> n.depth() <= 1));
    }

    @Test
    void citationNetwork_nonExistentPaper_shouldReturnEmptyNetwork() {
        CitationNetworkDTO result = paperService.getCitationNetwork("non-existent", 2);

        assertNotNull(result);
        assertTrue(result.nodes().isEmpty());
        assertTrue(result.edges().isEmpty());
    }
}

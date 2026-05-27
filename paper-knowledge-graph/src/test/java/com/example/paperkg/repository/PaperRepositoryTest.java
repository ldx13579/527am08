package com.example.paperkg.repository;

import com.example.paperkg.model.Author;
import com.example.paperkg.model.Paper;
import com.example.paperkg.model.Venue;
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

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PaperRepositoryTest {

    @Container
    @ServiceConnection
    static Neo4jContainer<?> neo4jContainer = new Neo4jContainer<>("neo4j:5.18-community")
            .withoutAuthentication();

    @Autowired
    private PaperRepository paperRepository;

    @Autowired
    private AuthorRepository authorRepository;

    @Autowired
    private VenueRepository venueRepository;

    @Autowired
    private Neo4jClient neo4jClient;

    @BeforeAll
    void setup() {
        neo4jClient.query("CREATE INDEX paper_paperId_idx IF NOT EXISTS FOR (p:Paper) ON (p.paperId)").run();
        neo4jClient.query("CREATE INDEX author_name_idx IF NOT EXISTS FOR (a:Author) ON (a.name)").run();

        Venue acl = venueRepository.save(new Venue("ACL", "CONFERENCE"));

        Author author1 = authorRepository.save(new Author("Alice Smith"));
        Author author2 = authorRepository.save(new Author("Bob Johnson"));

        Paper paper1 = new Paper("paper-001", "Attention Is All You Need Revisited", 2024);
        paper1.setAuthors(List.of(author1, author2));
        paper1.setVenue(acl);
        paperRepository.save(paper1);

        Paper paper2 = new Paper("paper-002", "Large Language Models for NLP", 2025);
        paper2.setAuthors(List.of(author1));
        paper2.setVenue(acl);
        paper2.setCitations(List.of(paper1));
        paperRepository.save(paper2);

        Paper paper3 = new Paper("paper-003", "Efficient Transformers Survey", 2025);
        paper3.setAuthors(List.of(author2));
        paper3.setVenue(acl);
        paper3.setCitations(List.of(paper1, paper2));
        paperRepository.save(paper3);
    }

    @Test
    void findByPaperId_shouldReturnPaper() {
        Optional<Paper> result = paperRepository.findByPaperId("paper-001");
        assertTrue(result.isPresent());
        assertEquals("Attention Is All You Need Revisited", result.get().getTitle());
    }

    @Test
    void findByPaperIdWithRelations_shouldIncludeAuthorsAndCitations() {
        Optional<Paper> result = paperRepository.findByPaperIdWithRelations("paper-002");
        assertTrue(result.isPresent());
        Paper paper = result.get();
        assertEquals("Large Language Models for NLP", paper.getTitle());
        assertFalse(paper.getAuthors().isEmpty());
        assertFalse(paper.getCitations().isEmpty());
        assertEquals("paper-001", paper.getCitations().get(0).getPaperId());
    }

    @Test
    void findByYear_shouldReturnCorrectPapers() {
        List<Paper> papers2025 = paperRepository.findByYear(2025);
        assertEquals(2, papers2025.size());
    }

    @Test
    void countPapersFromYear_shouldCountCorrectly() {
        long count = paperRepository.countPapersFromYear(2024);
        assertEquals(3, count);
    }

    @Test
    void searchByKeyword_shouldFindMatchingPapers() {
        List<Paper> results = paperRepository.searchByKeyword("Transformer");
        assertFalse(results.isEmpty());
        assertTrue(results.stream().anyMatch(p -> p.getTitle().contains("Transformer")));
    }
}

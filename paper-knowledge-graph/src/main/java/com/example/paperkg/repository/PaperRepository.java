package com.example.paperkg.repository;

import com.example.paperkg.model.Paper;
import org.springframework.data.neo4j.repository.Neo4jRepository;
import org.springframework.data.neo4j.repository.query.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaperRepository extends Neo4jRepository<Paper, Long> {

    Optional<Paper> findByPaperId(String paperId);

    @Query("MATCH (p:Paper {paperId: $paperId}) " +
           "OPTIONAL MATCH (p)-[r1:AUTHORED_BY]->(a:Author) " +
           "OPTIONAL MATCH (p)-[r2:PUBLISHED_AT]->(v:Venue) " +
           "OPTIONAL MATCH (p)-[r3:CITES]->(cited:Paper) " +
           "RETURN p, collect(r1), collect(DISTINCT a), collect(r2), collect(DISTINCT v), collect(r3), collect(DISTINCT cited)")
    Optional<Paper> findByPaperIdWithRelations(@Param("paperId") String paperId);

    @Query("MATCH (p:Paper) WHERE p.year >= $fromYear RETURN count(p)")
    long countPapersFromYear(@Param("fromYear") int fromYear);

    List<Paper> findByYear(int year);

    @Query("MATCH (p:Paper) WHERE p.title CONTAINS $keyword RETURN p LIMIT 20")
    List<Paper> searchByKeyword(@Param("keyword") String keyword);

    @Query("MATCH (p:Paper)-[:PUBLISHED_AT]->(v:Venue {name: $venue}) " +
           "WHERE p.year = $year RETURN p")
    List<Paper> findByVenueAndYear(@Param("venue") String venue, @Param("year") int year);
}

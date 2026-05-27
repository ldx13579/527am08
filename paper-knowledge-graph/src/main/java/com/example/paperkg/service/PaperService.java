package com.example.paperkg.service;

import com.example.paperkg.dto.CitationEdgeDTO;
import com.example.paperkg.dto.CitationNetworkDTO;
import com.example.paperkg.dto.PaperNodeDTO;
import com.example.paperkg.model.Paper;
import com.example.paperkg.repository.PaperRepository;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class PaperService {

    private final PaperRepository paperRepository;
    private final Neo4jClient neo4jClient;

    public PaperService(PaperRepository paperRepository, Neo4jClient neo4jClient) {
        this.paperRepository = paperRepository;
        this.neo4jClient = neo4jClient;
    }

    public Paper getPaperById(String paperId) {
        return paperRepository.findByPaperIdWithRelations(paperId).orElse(null);
    }

    public CitationNetworkDTO getCitationNetwork(String paperId, int depth) {
        if (depth < 1) depth = 1;
        if (depth > 5) depth = 5;

        String nodesQuery = String.format(
                "MATCH (root:Paper {paperId: $paperId}) " +
                "MATCH path = (root)-[:CITES*1..%d]->(cited:Paper) " +
                "OPTIONAL MATCH (cited)-[:PUBLISHED_AT]->(v:Venue) " +
                "WITH cited, v, min(length(path)) AS depth " +
                "RETURN cited.paperId AS paperId, cited.title AS title, " +
                "cited.year AS year, v.name AS venue, depth " +
                "ORDER BY depth, year DESC", depth);

        String edgesQuery = String.format(
                "MATCH (root:Paper {paperId: $paperId}) " +
                "MATCH path = (root)-[:CITES*1..%d]->(cited:Paper) " +
                "WITH relationships(path) AS rels " +
                "UNWIND rels AS r " +
                "WITH DISTINCT startNode(r) AS fromNode, endNode(r) AS toNode " +
                "RETURN fromNode.paperId AS fromPaperId, toNode.paperId AS toPaperId", depth);

        List<PaperNodeDTO> nodes = new ArrayList<>();
        Collection<Map<String, Object>> nodesResult = neo4jClient.query(nodesQuery)
                .bind(paperId).to("paperId")
                .fetch().all();

        int maxDepthReached = 0;
        for (Map<String, Object> row : nodesResult) {
            if (row.get("paperId") == null) continue;
            int d = ((Number) row.get("depth")).intValue();
            maxDepthReached = Math.max(maxDepthReached, d);
            nodes.add(new PaperNodeDTO(
                    (String) row.get("paperId"),
                    (String) row.get("title"),
                    ((Number) row.get("year")).intValue(),
                    (String) row.get("venue"),
                    d
            ));
        }

        List<CitationEdgeDTO> edges = new ArrayList<>();
        Collection<Map<String, Object>> edgesResult = neo4jClient.query(edgesQuery)
                .bind(paperId).to("paperId")
                .fetch().all();

        for (Map<String, Object> row : edgesResult) {
            edges.add(new CitationEdgeDTO(
                    (String) row.get("fromPaperId"),
                    (String) row.get("toPaperId")
            ));
        }

        Paper rootPaper = paperRepository.findByPaperId(paperId).orElse(null);
        PaperNodeDTO rootNode = rootPaper != null
                ? new PaperNodeDTO(rootPaper.getPaperId(), rootPaper.getTitle(), rootPaper.getYear(),
                    rootPaper.getVenue() != null ? rootPaper.getVenue().getName() : null, 0)
                : null;

        return new CitationNetworkDTO(rootNode, nodes, edges, nodes.size(), maxDepthReached);
    }

    public List<Paper> searchPapers(String keyword, Integer year) {
        if (year != null) {
            return paperRepository.findByYear(year).stream()
                    .filter(p -> p.getTitle() != null && p.getTitle().toLowerCase().contains(keyword.toLowerCase()))
                    .toList();
        }
        return paperRepository.searchByKeyword(keyword);
    }

    public List<Paper> getPapersByVenue(String venue, int year) {
        return paperRepository.findByVenueAndYear(venue, year);
    }
}

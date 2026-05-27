package com.example.paperkg.controller;

import com.example.paperkg.dto.CitationNetworkDTO;
import com.example.paperkg.model.Paper;
import com.example.paperkg.service.PaperService;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;

import java.util.List;

@Controller
public class PaperGraphQLController {

    private final PaperService paperService;

    public PaperGraphQLController(PaperService paperService) {
        this.paperService = paperService;
    }

    @QueryMapping
    public Paper paperById(@Argument String id) {
        return paperService.getPaperById(id);
    }

    @QueryMapping
    public CitationNetworkDTO citationNetwork(@Argument String paperId, @Argument int depth) {
        if (depth < 1 || depth > 5) {
            throw new IllegalArgumentException("depth must be between 1 and 5");
        }
        return paperService.getCitationNetwork(paperId, depth);
    }

    @QueryMapping
    public List<Paper> searchPapers(@Argument String keyword, @Argument Integer year) {
        return paperService.searchPapers(keyword, year);
    }

    @QueryMapping
    public List<Paper> papersByVenue(@Argument String venue, @Argument int year) {
        return paperService.getPapersByVenue(venue, year);
    }
}

package com.example.paperkg.dto;

import java.util.List;

public record CitationNetworkDTO(
        PaperNodeDTO root,
        List<PaperNodeDTO> nodes,
        List<CitationEdgeDTO> edges,
        int totalNodes,
        int maxDepthReached
) {}

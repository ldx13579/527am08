package com.example.paperkg.dto;

public record PaperNodeDTO(
        String paperId,
        String title,
        int year,
        String venue,
        int depth
) {}

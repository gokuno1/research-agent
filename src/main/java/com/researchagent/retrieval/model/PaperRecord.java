package com.researchagent.retrieval.model;

import java.util.List;

public record PaperRecord(
        String paperId,
        String title,
        String abstractText,
        List<String> citations,
        String fullText
) {
}

package com.researchagent.retrieval;

import com.researchagent.retrieval.model.PaperRecord;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ArxivClient {

    public List<PaperRecord> search(String query) {
        String id = "arxiv:" + Math.abs(query.hashCode());
        PaperRecord fallback = new PaperRecord(
                id,
                "ArXiv result placeholder for " + query,
                "No abstract parsed from arXiv XML in this initial version.",
                List.of(),
                "");
        return List.of(fallback);
    }
}

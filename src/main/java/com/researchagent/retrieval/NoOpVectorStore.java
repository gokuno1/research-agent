package com.researchagent.retrieval;

import java.util.Collections;
import java.util.List;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

public final class NoOpVectorStore implements VectorStore {

    @Override
    public void add(List<Document> documents) {
        // intentionally empty — no embeddings / external DB required for startup
    }

    @Override
    public void delete(List<String> idList) {
    }

    @Override
    public void delete(Filter.Expression filterExpression) {
    }

    @Override
    public List<Document> similaritySearch(SearchRequest request) {
        return Collections.emptyList();
    }
}

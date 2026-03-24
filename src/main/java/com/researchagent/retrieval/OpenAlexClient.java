package com.researchagent.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.researchagent.retrieval.model.PaperRecord;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class OpenAlexClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAlexClient.class);

    private final RestClient client;

    public OpenAlexClient(RestClient.Builder builder) {
        this.client = builder.baseUrl("https://api.openalex.org").build();
    }

    public List<PaperRecord> search(String query) {
        try {
            JsonNode root = client.get()
                    .uri(uriBuilder -> uriBuilder.path("/works").queryParam("search", query).queryParam("per-page", 5).build())
                    .retrieve()
                    .body(JsonNode.class);
            List<PaperRecord> papers = new ArrayList<>();
            if (root == null || root.get("results") == null) {
                return papers;
            }
            for (JsonNode node : root.get("results")) {
                String id = node.path("id").asText("unknown");
                String title = node.path("display_name").asText("");
                String abs = node.path("abstract_inverted_index").toString();
                papers.add(new PaperRecord(id, title, abs, List.of(), ""));
            }
            return papers;
        } catch (Exception ex) {
            log.warn("OpenAlex search failed (returning 0 papers): {}", ex.toString());
            return List.of();
        }
    }
}

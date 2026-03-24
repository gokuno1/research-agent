package com.researchagent.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.researchagent.domain.DomainProfile;
import com.researchagent.retrieval.model.PaperRecord;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * OpenAlex works retrieval. Optionally narrows results using official topic filters on works
 * (<a href="https://docs.openalex.org/api-entities/works/filter-works">filter works</a>):
 * resolves topic entities via {@code GET /topics?search=}
 * (<a href="https://docs.openalex.org/api-entities/topics/topic-object">topics</a>),
 * then applies {@code filter=topics.id} with OR across the top-matching topic ids.
 */
@Component
public class OpenAlexClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAlexClient.class);

    private final RestClient client;
    private final boolean useTopics;
    private final int topicIdLimit;
    private final int worksPerPage;
    private final int topicSearchPerPage;
    private final int topicSearchPhraseMaxChars;

    public OpenAlexClient(
            RestClient.Builder builder,
            @Value("${agent.openalex.use-topics:true}") boolean useTopics,
            @Value("${agent.openalex.topic-id-limit:3}") int topicIdLimit,
            @Value("${agent.openalex.works-per-page:5}") int worksPerPage,
            @Value("${agent.openalex.topic-search-per-page:8}") int topicSearchPerPage,
            @Value("${agent.openalex.topic-search-phrase-max-chars:320}") int topicSearchPhraseMaxChars,
            @Value("${agent.openalex.user-agent:research-agent/0.0.1}") String userAgent) {
        this.client = builder.baseUrl("https://api.openalex.org")
                .defaultHeader(HttpHeaders.USER_AGENT, userAgent)
                .build();
        this.useTopics = useTopics;
        this.topicIdLimit = Math.max(1, topicIdLimit);
        this.worksPerPage = Math.max(1, worksPerPage);
        this.topicSearchPerPage = Math.max(1, topicSearchPerPage);
        this.topicSearchPhraseMaxChars = Math.max(40, topicSearchPhraseMaxChars);
    }

    /**
     * Search works. When {@code domain} is non-empty and topic usage is enabled, resolves OpenAlex topic IDs
     * from the domain label/terms (and question fallback), then filters works with {@code topics.id}.
     */
    public List<PaperRecord> search(String query, DomainProfile domain) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return List.of();
        }
        List<String> topicIds = List.of();
        if (useTopics) {
            String phrase = topicSearchPhrase(domain, q);
            topicIds = searchTopicIds(phrase);
            if (!topicIds.isEmpty()) {
                log.info("OpenAlex: applying topics.id filter with {} topic ids", topicIds.size());
            }
        }
        if (!topicIds.isEmpty()) {
            String filter = buildTopicsFilter(topicIds);
            List<PaperRecord> narrowed = fetchWorks(q, filter);
            if (!narrowed.isEmpty()) {
                return narrowed;
            }
            log.info("OpenAlex: zero works with topics.id filter; falling back to search-only");
        }
        return fetchWorks(q, null);
    }

    private List<PaperRecord> fetchWorks(String searchQuery, String filterOrNull) {
        try {
            JsonNode root = client.get()
                    .uri(uriBuilder -> {
                        var ub = uriBuilder.path("/works")
                                .queryParam("search", searchQuery)
                                .queryParam("per-page", worksPerPage);
                        if (filterOrNull != null && !filterOrNull.isBlank()) {
                            ub.queryParam("filter", filterOrNull);
                        }
                        return ub.build();
                    })
                    .retrieve()
                    .body(JsonNode.class);
            return parseWorks(root);
        } catch (Exception ex) {
            log.warn("OpenAlex works request failed (returning 0 papers): {}", ex.toString());
            return List.of();
        }
    }

    private List<PaperRecord> parseWorks(JsonNode root) {
        List<PaperRecord> papers = new ArrayList<>();
        if (root == null || root.get("results") == null || !root.get("results").isArray()) {
            return papers;
        }
        for (JsonNode node : root.get("results")) {
            String id = node.path("id").asText("unknown");
            String title = node.path("display_name").asText("");
            String abs = node.path("abstract_inverted_index").toString();
            papers.add(new PaperRecord(id, title, abs, List.of(), ""));
        }
        return papers;
    }

    /**
     * Resolves topic entity IDs using {@code GET https://api.openalex.org/topics?search=...}.
     */
    private List<String> searchTopicIds(String phrase) {
        if (phrase == null || phrase.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = client.get()
                    .uri(uriBuilder -> uriBuilder.path("/topics")
                            .queryParam("search", phrase)
                            .queryParam("per-page", topicSearchPerPage)
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("results") || !root.get("results").isArray()) {
                return List.of();
            }
            List<String> ids = new ArrayList<>();
            for (JsonNode node : root.get("results")) {
                String id = node.path("id").asText("").trim();
                if (!id.isEmpty()) {
                    String normalized = normalizeTopicIdForFilter(id);
                    if (!normalized.isEmpty()) {
                        ids.add(normalized);
                    }
                }
                if (ids.size() >= topicIdLimit) {
                    break;
                }
            }
            log.debug("OpenAlex topics search matched {} topic ids (phraseChars={})", ids.size(), phrase.length());
            return ids;
        } catch (Exception ex) {
            log.warn("OpenAlex topics search failed (continuing without topic filter): {}", ex.toString());
            return List.of();
        }
    }

    private static String normalizeTopicIdForFilter(String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        String t = id.trim();
        if (t.startsWith("http")) {
            return t;
        }
        if (t.startsWith("T") && t.length() > 1) {
            return "https://openalex.org/" + t;
        }
        return t;
    }

    private static String buildTopicsFilter(List<String> openAlexTopicIds) {
        if (openAlexTopicIds == null || openAlexTopicIds.isEmpty()) {
            return "";
        }
        return "topics.id:" + String.join("|", openAlexTopicIds);
    }

    private String topicSearchPhrase(DomainProfile domain, String question) {
        StringBuilder sb = new StringBuilder();
        if (domain != null) {
            if (domain.domainLabel() != null && !domain.domainLabel().isBlank()) {
                sb.append(domain.domainLabel().trim());
            }
            if (domain.domainTerms() != null && !domain.domainTerms().isEmpty()) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(String.join(" ", domain.domainTerms().stream().limit(10).toList()));
            }
        }
        if (sb.length() < 24 && question != null) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(question.trim());
        }
        String raw = sb.toString().trim();
        if (raw.length() > topicSearchPhraseMaxChars) {
            raw = raw.substring(0, topicSearchPhraseMaxChars);
        }
        return raw;
    }
}

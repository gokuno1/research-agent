package com.researchagent.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.researchagent.domain.DomainProfile;
import com.researchagent.retrieval.model.RetrievalBatch;
import com.researchagent.retrieval.model.SelectedField;
import com.researchagent.retrieval.model.SelectedSubfields;
import com.researchagent.retrieval.model.SubfieldRecord;
import com.researchagent.retrieval.model.PaperRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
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
    private final String apiKey;
    private final QuestionFieldSelector questionFieldSelector;
    private final SubfieldSelector subfieldSelector;

    public OpenAlexClient(
            RestClient.Builder builder,
            QuestionFieldSelector questionFieldSelector,
            SubfieldSelector subfieldSelector,
            @Value("${agent.openalex.use-topics:true}") boolean useTopics,
            @Value("${agent.openalex.topic-id-limit:3}") int topicIdLimit,
            @Value("${agent.openalex.works-per-page:5}") int worksPerPage,
            @Value("${agent.openalex.topic-search-per-page:8}") int topicSearchPerPage,
            @Value("${agent.openalex.topic-search-phrase-max-chars:320}") int topicSearchPhraseMaxChars,
            @Value("${agent.openalex.api-key:}") String apiKey,
            @Value("${agent.openalex.user-agent:research-agent/0.0.1}") String userAgent) {
        this.client = builder.baseUrl("https://api.openalex.org")
                .defaultHeader(HttpHeaders.USER_AGENT, userAgent)
                .build();
        this.questionFieldSelector = questionFieldSelector;
        this.subfieldSelector = subfieldSelector;
        this.useTopics = useTopics;
        this.topicIdLimit = Math.max(1, topicIdLimit);
        this.worksPerPage = Math.max(1, worksPerPage);
        this.topicSearchPerPage = Math.max(1, topicSearchPerPage);
        this.topicSearchPhraseMaxChars = Math.max(40, topicSearchPhraseMaxChars);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    public RetrievalBatch search(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return new RetrievalBatch(List.of(), DomainProfile.empty());
        }
        SubfieldSearchResult routed = searchUsingSelectedSubfields(q);
        if (!routed.papers().isEmpty()) {
            return new RetrievalBatch(routed.papers(), routed.domain());
        }
        List<String> topicIds = List.of();
        if (useTopics) {
            String phrase = topicSearchPhrase(q);
            topicIds = searchTopicIds(phrase);
            if (!topicIds.isEmpty()) {
                log.info("OpenAlex: applying topics.id filter with {} topic ids", topicIds.size());
            }
        }
        if (!topicIds.isEmpty()) {
            String filter = buildTopicsFilter(topicIds);
            List<PaperRecord> narrowed = fetchWorks(q, filter);
            if (!narrowed.isEmpty()) {
                return new RetrievalBatch(narrowed, DomainProfile.empty());
            }
            log.info("OpenAlex: zero works with topics.id filter; falling back to search-only");
        }
        return new RetrievalBatch(fetchWorks(q, null), DomainProfile.empty());
    }

    private SubfieldSearchResult searchUsingSelectedSubfields(String question) {
        try {
            SelectedField selectedField = questionFieldSelector.select(question);
            List<SubfieldRecord> subfields = fetchSubfields(selectedField.fieldId());
            if (subfields.isEmpty()) {
                return new SubfieldSearchResult(List.of(), DomainProfile.empty());
            }
            SelectedSubfields selected = subfieldSelector.select(question, selectedField, subfields);
            List<String> topSubfieldIds = selected.subfieldIds().stream().limit(2).toList();
            if (topSubfieldIds.isEmpty()) {
                return new SubfieldSearchResult(List.of(), DomainProfile.empty());
            }
            Map<String, PaperRecord> dedup = new LinkedHashMap<>();
            for (String subfieldId : topSubfieldIds) {
                List<PaperRecord> works = fetchWorksBySubfield(subfieldId);
                for (PaperRecord paper : works) {
                    dedup.putIfAbsent(paper.paperId(), paper);
                }
            }
            log.info(
                    "OpenAlex subfield retrieval: fieldId={} selectedSubfields={} papers={}",
                    selectedField.fieldId(),
                    topSubfieldIds.size(),
                    dedup.size());
            DomainProfile domain = domainFromRouting(question, selectedField, topSubfieldIds, subfields);
            return new SubfieldSearchResult(new ArrayList<>(dedup.values()), domain);
        } catch (Exception ex) {
            log.warn("OpenAlex subfield-based retrieval failed (falling back): {}", ex.toString());
            return new SubfieldSearchResult(List.of(), DomainProfile.empty());
        }
    }

    private List<PaperRecord> fetchWorks(String searchQueryOrNull, String filterOrNull) {
        try {
            JsonNode root = client.get()
                    .uri(uriBuilder -> {
                        var ub = uriBuilder.path("/works")
                                .queryParam("per-page", worksPerPage);
                        if (searchQueryOrNull != null && !searchQueryOrNull.isBlank()) {
                            ub.queryParam("search", searchQueryOrNull);
                        }
                        if (!apiKey.isBlank()) {
                            ub.queryParam("api_key", apiKey);
                        }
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

    private List<PaperRecord> fetchWorksBySubfield(String subfieldId) {
        String normalizedSubfieldId = normalizeSubfieldIdForFilter(subfieldId);
        if (normalizedSubfieldId.isBlank()) {
            return List.of();
        }
        String filter = "primary_topic.subfield.id:" + normalizedSubfieldId;
        return fetchWorks(null, filter);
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

    private List<SubfieldRecord> fetchSubfields(int fieldId) {
        try {
            JsonNode root = client.get()
                    .uri(uriBuilder -> {
                        var ub = uriBuilder.path("/subfields")
                                .queryParam("filter", buildSubfieldsFilter(fieldId))
                                .queryParam("per_page", 100);
                        if (!apiKey.isBlank()) {
                            ub.queryParam("api_key", apiKey);
                        }
                        return ub.build();
                    })
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("results") || !root.get("results").isArray()) {
                return List.of();
            }
            List<SubfieldRecord> out = new ArrayList<>();
            for (JsonNode node : root.get("results")) {
                String id = node.path("id").asText("").trim();
                String displayName = node.path("display_name").asText("").trim();
                String description = node.path("description").asText("").trim();
                String worksApiUrl = node.path("works_api_url").asText("").trim();
                if (!id.isEmpty() && !displayName.isEmpty()) {
                    out.add(new SubfieldRecord(id, displayName, description, worksApiUrl));
                }
            }
            return out;
        } catch (Exception ex) {
            log.warn("OpenAlex subfields request failed: {}", ex.toString());
            return List.of();
        }
    }

    static String buildSubfieldsFilter(int fieldId) {
        return "field.id:" + fieldId;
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

    private static final String SUBFIELD_URL_PREFIX = "https://openalex.org/subfields/";

    private static String normalizeSubfieldIdForFilter(String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        String t = id.trim();
        if (t.startsWith(SUBFIELD_URL_PREFIX)) {
            return t.substring(SUBFIELD_URL_PREFIX.length());
        }
        if (t.startsWith("http")) {
            int lastSlash = t.lastIndexOf('/');
            return lastSlash >= 0 && lastSlash < t.length() - 1 ? t.substring(lastSlash + 1) : "";
        }
        return t;
    }

    private static String buildTopicsFilter(List<String> openAlexTopicIds) {
        if (openAlexTopicIds == null || openAlexTopicIds.isEmpty()) {
            return "";
        }
        return "topics.id:" + String.join("|", openAlexTopicIds);
    }

    private String topicSearchPhrase(String question) {
        String raw = question == null ? "" : question.trim();
        if (raw.length() > topicSearchPhraseMaxChars) {
            raw = raw.substring(0, topicSearchPhraseMaxChars);
        }
        return raw;
    }

    private static DomainProfile domainFromRouting(
            String question,
            SelectedField selectedField,
            List<String> selectedSubfieldIds,
            List<SubfieldRecord> allSubfields) {
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        addTerms(terms, selectedField.fieldName());
        addTerms(terms, selectedField.domain());

        Map<String, String> subfieldNameById = new LinkedHashMap<>();
        for (SubfieldRecord subfield : allSubfields) {
            subfieldNameById.put(subfield.id(), subfield.displayName());
        }
        for (String selectedSubfieldId : selectedSubfieldIds) {
            addTerms(terms, subfieldNameById.get(selectedSubfieldId));
        }

        String normalizedQuestion = question == null ? "" : question.toLowerCase(Locale.ROOT).trim();
        return new DomainProfile(List.copyOf(terms), normalizedQuestion, selectedField.fieldName());
    }

    private static void addTerms(LinkedHashSet<String> out, String source) {
        if (source == null || source.isBlank()) {
            return;
        }
        String[] parts = source.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        for (String part : parts) {
            if (part.length() >= 3) {
                out.add(part);
            }
        }
    }

    private record SubfieldSearchResult(List<PaperRecord> papers, DomainProfile domain) {
    }
}

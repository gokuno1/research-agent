package com.researchagent.agents;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchagent.api.dto.HypothesisResponse;
import com.researchagent.agents.prompt.PromptCatalog;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import com.researchagent.domain.DomainProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ContradictionAgent {

    private static final Logger log = LoggerFactory.getLogger(ContradictionAgent.class);

    private static final Pattern CROSS_DOMAIN_MARKERS = Pattern.compile(
            "\\b(5g|lte|mec|mobile edge|cellular|\\bran\\b|radio access)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CACHE_SERVING_DOMAIN = Pattern.compile(
            "\\b(cache|caching|cdn|serving|eviction|tail latency|hit rate|miss)\\b",
            Pattern.CASE_INSENSITIVE);

    private final StructuredLlmClient structuredLlm;
    private final LlmJsonParser jsonParser;
    private final ObjectMapper objectMapper;

    public ContradictionAgent(
            StructuredLlmClient structuredLlm,
            LlmJsonParser jsonParser,
            ObjectMapper objectMapper) {
        this.structuredLlm = structuredLlm;
        this.jsonParser = jsonParser;
        this.objectMapper = objectMapper;
    }

    public List<HypothesisResponse.ContradictionCluster> detect(
            List<HypothesisResponse.ValidatedHypothesis> hypotheses,
            DomainProfile domain) {
        if (hypotheses == null || hypotheses.isEmpty()) {
            log.info("Contradiction detection: skipped (no hypotheses)");
            return List.of();
        }

        final String userPayload;
        try {
            userPayload = buildUserJson(hypotheses, domain);
        } catch (JsonProcessingException e) {
            log.warn("Contradiction detection: failed to build user JSON — {}", e.toString());
            return List.of();
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
            try {
                String raw = structuredLlm.completeJson(PromptCatalog.CONTRADICTION_CHECK, user);
                List<HypothesisResponse.ContradictionCluster> parsed =
                        parseAndFilterContradictions(raw, hypotheses.size(), domain, hypotheses);
                log.info(
                        "Contradiction detection: success attempt={} clusters={} rawJsonChars={}",
                        attempt + 1,
                        parsed.size(),
                        raw.length());
                return parsed;
            } catch (JsonProcessingException | IllegalArgumentException e) {
                log.warn("Contradiction detection: LLM parse failed attempt {} — {}", attempt + 1, e.toString());
            }
        }
        log.warn("Contradiction detection: LLM unavailable; returning empty (no fabricated contradictions)");
        return List.of();
    }

    private String buildUserJson(List<HypothesisResponse.ValidatedHypothesis> hypotheses, DomainProfile domain)
            throws JsonProcessingException {
        ArrayNode arr = objectMapper.createArrayNode();
        for (int i = 0; i < hypotheses.size(); i++) {
            HypothesisResponse.ValidatedHypothesis h = hypotheses.get(i);
            ObjectNode o = objectMapper.createObjectNode();
            o.put("id", "h" + i);
            o.put("statement", h.statement());
            o.put("scope", h.scope());
            o.set("supporting_evidence", objectMapper.valueToTree(h.supporting_evidence()));
            arr.add(o);
        }
        ObjectNode root = objectMapper.createObjectNode();
        root.set("hypotheses", arr);
        root.set("domain_terms", objectMapper.valueToTree(domain.domainTerms()));
        root.put("variable_focus", variableFocus(domain));
        return objectMapper.writeValueAsString(root);
    }

    private static String variableFocus(DomainProfile domain) {
        String label = domain.domainLabel() == null ? "" : domain.domainLabel().trim();
        String terms = domain.domainTerms().isEmpty()
                ? ""
                : String.join(", ", domain.domainTerms().stream().limit(14).toList());
        if (!label.isEmpty() && !terms.isEmpty()) {
            return label + " | " + terms;
        }
        if (!label.isEmpty()) {
            return label;
        }
        return terms;
    }

    private List<HypothesisResponse.ContradictionCluster> parseAndFilterContradictions(
            String raw,
            int hypothesisCount,
            DomainProfile domain,
            List<HypothesisResponse.ValidatedHypothesis> hypotheses)
            throws JsonProcessingException {
        JsonNode root = jsonParser.parseTree(raw);
        JsonNode arr = root.get("contradictions");
        if (arr == null || !arr.isArray()) {
            throw new IllegalArgumentException("Missing contradictions array");
        }
        List<HypothesisResponse.ContradictionCluster> out = new ArrayList<>();
        for (JsonNode node : arr) {
            String hid = LlmJsonParser.textAt(node, "hypothesis_id").trim();
            String conflict = LlmJsonParser.textAt(node, "conflict").trim();
            if (hid.isEmpty() || conflict.isEmpty()) {
                continue;
            }
            if (!hid.matches("^h\\d+$")) {
                continue;
            }
            int idx;
            try {
                idx = Integer.parseInt(hid.substring(1));
            } catch (NumberFormatException e) {
                continue;
            }
            if (idx < 0 || idx >= hypothesisCount) {
                continue;
            }
            List<String> papers = LlmJsonParser.stringListAt(node, "source_papers");
            if (papers.isEmpty()) {
                continue;
            }
            if (papers.size() == 1 && "unknown".equalsIgnoreCase(papers.get(0).trim())) {
                continue;
            }
            HypothesisResponse.ValidatedHypothesis h = hypotheses.get(idx);
            if (misalignedWithDomain(domain, conflict)) {
                continue;
            }
            out.add(new HypothesisResponse.ContradictionCluster(hid, conflict, papers));
        }
        return out;
    }

    /**
     * Drops clusters that smell like cross-domain noise relative to a cache/serving-style question.
     */
    private static boolean misalignedWithDomain(DomainProfile domain, String conflict) {
        String q = domain.normalizedQuestion();
        boolean qLooksCache = CACHE_SERVING_DOMAIN.matcher(q).find();
        if (qLooksCache) {
            String cLow = conflict.toLowerCase(Locale.ROOT);
            boolean conflictWireless = CROSS_DOMAIN_MARKERS.matcher(cLow).find();
            boolean conflictAlsoServing = CACHE_SERVING_DOMAIN.matcher(cLow).find();
            if (conflictWireless && !conflictAlsoServing) {
                return true;
            }
        }
        return false;
    }
}

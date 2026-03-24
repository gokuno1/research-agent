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
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ContradictionAgent {

    private static final Logger log = LoggerFactory.getLogger(ContradictionAgent.class);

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

    public List<HypothesisResponse.ContradictionCluster> detect(List<HypothesisResponse.ValidatedHypothesis> hypotheses) {
        if (hypotheses == null || hypotheses.isEmpty()) {
            log.info("Contradiction detection: skipped (no hypotheses)");
            return List.of();
        }

        List<HypothesisResponse.ContradictionCluster> heuristic = heuristicContradictions(hypotheses);
        log.info(
                "Contradiction detection: heuristic clusters={} (before LLM)",
                heuristic.size());
        final String userPayload;
        try {
            userPayload = buildUserJson(hypotheses);
        } catch (JsonProcessingException e) {
            log.warn("Contradiction detection: failed to build user JSON; using heuristic only — {}", e.toString());
            return heuristic;
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
            try {
                String raw = structuredLlm.completeJson(PromptCatalog.CONTRADICTION_CHECK, user);
                List<HypothesisResponse.ContradictionCluster> model = parseContradictions(raw, hypotheses.size());
                List<HypothesisResponse.ContradictionCluster> merged = mergeDistinct(heuristic, model);
                log.info(
                        "Contradiction detection: LLM success attempt={} modelClusters={} mergedTotal={} rawJsonChars={}",
                        attempt + 1,
                        model.size(),
                        merged.size(),
                        raw.length());
                return merged;
            } catch (JsonProcessingException | IllegalArgumentException e) {
                log.warn("Contradiction detection: LLM parse failed attempt {} — {}", attempt + 1, e.toString());
            }
        }
        log.warn("Contradiction detection: LLM unavailable after retry; returning heuristic-only (count={})", heuristic.size());
        return heuristic;
    }

    private List<HypothesisResponse.ContradictionCluster> mergeDistinct(
            List<HypothesisResponse.ContradictionCluster> a,
            List<HypothesisResponse.ContradictionCluster> b) {
        List<HypothesisResponse.ContradictionCluster> out = new ArrayList<>(a);
        for (HypothesisResponse.ContradictionCluster c : b) {
            boolean dup = a.stream().anyMatch(
                    x -> x.hypothesis_id().equals(c.hypothesis_id()) && x.conflict().equals(c.conflict()));
            if (!dup) {
                out.add(c);
            }
        }
        return out;
    }

    private String buildUserJson(List<HypothesisResponse.ValidatedHypothesis> hypotheses) throws JsonProcessingException {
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
        return objectMapper.writeValueAsString(root);
    }

    private List<HypothesisResponse.ContradictionCluster> parseContradictions(String raw, int hypothesisCount)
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
                papers = List.of("unknown");
            }
            out.add(new HypothesisResponse.ContradictionCluster(hid, conflict, papers));
        }
        return out;
    }

    private List<HypothesisResponse.ContradictionCluster> heuristicContradictions(
            List<HypothesisResponse.ValidatedHypothesis> hypotheses) {
        List<HypothesisResponse.ContradictionCluster> out = new ArrayList<>();
        for (int i = 0; i < hypotheses.size(); i++) {
            if (hypotheses.get(i).statement().toLowerCase().contains("always")) {
                out.add(new HypothesisResponse.ContradictionCluster(
                        "h" + i,
                        "Overgeneralized statement detected (universal quantifier)",
                        List.of("unknown")));
            }
        }
        return out;
    }
}

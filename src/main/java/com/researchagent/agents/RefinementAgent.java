package com.researchagent.agents;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchagent.api.dto.HypothesisResponse;
import com.researchagent.agents.prompt.PromptCatalog;
import com.researchagent.agents.support.HypothesisNodeMapper;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class RefinementAgent {

    private static final Logger log = LoggerFactory.getLogger(RefinementAgent.class);

    private final StructuredLlmClient structuredLlm;
    private final LlmJsonParser jsonParser;
    private final ObjectMapper objectMapper;

    public RefinementAgent(
            StructuredLlmClient structuredLlm,
            LlmJsonParser jsonParser,
            ObjectMapper objectMapper) {
        this.structuredLlm = structuredLlm;
        this.jsonParser = jsonParser;
        this.objectMapper = objectMapper;
    }

    public List<HypothesisResponse.ValidatedHypothesis> refine(
            String researchQuestion,
            List<HypothesisResponse.ValidatedHypothesis> hypotheses,
            List<HypothesisResponse.ContradictionCluster> contradictions) {
        if (hypotheses == null || hypotheses.isEmpty()) {
            log.info("Refinement: skipped (no hypotheses)");
            return List.of();
        }
        log.info(
                "Refinement: starting (hypotheses={} contradictionClusters={})",
                hypotheses.size(),
                contradictions == null ? 0 : contradictions.size());

        final String userPayload;
        try {
            userPayload = buildUserJson(researchQuestion, hypotheses, contradictions);
        } catch (JsonProcessingException e) {
            log.warn("Refinement: failed to serialize input; applying scope-only bounds — {}", e.toString());
            return ensureBoundedScope(hypotheses);
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
            try {
                String raw = structuredLlm.completeJson(PromptCatalog.REFINEMENT, user);
                List<HypothesisResponse.ValidatedHypothesis> parsed = parseRefined(raw, hypotheses);
                log.info(
                        "Refinement: LLM success attempt={} outCount={} rawJsonChars={}",
                        attempt + 1,
                        parsed.size(),
                        raw.length());
                return ensureBoundedScope(parsed);
            } catch (JsonProcessingException | IllegalArgumentException e) {
                log.warn("Refinement: LLM parse failed attempt {} — {}", attempt + 1, e.toString());
            }
        }
        log.warn("Refinement: LLM failed after retry; returning bounded copies of original hypotheses");
        return ensureBoundedScope(hypotheses);
    }

    private List<HypothesisResponse.ValidatedHypothesis> ensureBoundedScope(
            List<HypothesisResponse.ValidatedHypothesis> hypotheses) {
        List<HypothesisResponse.ValidatedHypothesis> refined = new ArrayList<>();
        for (HypothesisResponse.ValidatedHypothesis h : hypotheses) {
            String scoped = h.scope() == null ? "" : h.scope();
            if (scoped.length() < 40) {
                scoped = scoped
                        + " — bounded to the workloads, resource limits, and measurement methodology implied by the research question.";
            }
            refined.add(new HypothesisResponse.ValidatedHypothesis(
                    h.statement(),
                    scoped,
                    h.confidence_score(),
                    h.supporting_evidence(),
                    h.contradictions(),
                    h.testable_predictions(),
                    h.failure_conditions()));
        }
        return refined;
    }

    private String buildUserJson(
            String researchQuestion,
            List<HypothesisResponse.ValidatedHypothesis> hypotheses,
            List<HypothesisResponse.ContradictionCluster> contradictions) throws JsonProcessingException {
        ArrayNode hypArr = objectMapper.createArrayNode();
        for (HypothesisResponse.ValidatedHypothesis h : hypotheses) {
            ObjectNode o = objectMapper.createObjectNode();
            o.put("statement", h.statement());
            o.put("scope", h.scope());
            o.put("confidence_score", h.confidence_score());
            o.set("supporting_evidence", objectMapper.valueToTree(h.supporting_evidence()));
            o.set("contradictions", objectMapper.valueToTree(h.contradictions()));
            o.set("testable_predictions", objectMapper.valueToTree(h.testable_predictions()));
            o.set("failure_conditions", objectMapper.valueToTree(h.failure_conditions()));
            hypArr.add(o);
        }
        ObjectNode root = objectMapper.createObjectNode();
        root.put("research_question", researchQuestion);
        root.set("hypotheses", hypArr);
        root.set("contradiction_clusters", objectMapper.valueToTree(contradictions));
        return objectMapper.writeValueAsString(root);
    }

    private List<HypothesisResponse.ValidatedHypothesis> parseRefined(
            String raw,
            List<HypothesisResponse.ValidatedHypothesis> originals) throws JsonProcessingException {
        JsonNode root = jsonParser.parseTree(raw);
        JsonNode arr = root.get("hypotheses");
        if (arr == null || !arr.isArray()) {
            throw new IllegalArgumentException("Missing hypotheses array");
        }
        List<HypothesisResponse.ValidatedHypothesis> out = new ArrayList<>();
        for (int i = 0; i < originals.size(); i++) {
            HypothesisResponse.ValidatedHypothesis original = originals.get(i);
            if (i < arr.size()) {
                out.add(HypothesisNodeMapper.toValidated(arr.get(i), original));
            } else {
                out.add(original);
            }
        }
        return out;
    }
}

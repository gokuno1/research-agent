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
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class HypothesisGeneratorAgent {

    private static final Logger log = LoggerFactory.getLogger(HypothesisGeneratorAgent.class);

    private final StructuredLlmClient structuredLlm;
    private final LlmJsonParser jsonParser;
    private final ObjectMapper objectMapper;

    public HypothesisGeneratorAgent(
            StructuredLlmClient structuredLlm,
            LlmJsonParser jsonParser,
            ObjectMapper objectMapper) {
        this.structuredLlm = structuredLlm;
        this.jsonParser = jsonParser;
        this.objectMapper = objectMapper;
    }

    public List<HypothesisResponse.ValidatedHypothesis> generate(
            String researchQuestion,
            List<Map<String, Object>> claims) {
        if (claims == null || claims.isEmpty()) {
            log.info("Hypothesis generation: skipped (no claims)");
            return List.of();
        }
        log.info("Hypothesis generation: starting (claimRows={})", claims.size());

        final String userPayload;
        try {
            userPayload = buildUserPayload(researchQuestion, claims);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize claims for hypothesis generation", e);
        }

        Exception lastError = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
            try {
                String raw = structuredLlm.completeJson(PromptCatalog.HYPOTHESIS_GENERATION, user);
                List<HypothesisResponse.ValidatedHypothesis> hyps = parseHypotheses(raw);
                log.info(
                        "Hypothesis generation: success (attempt={} hypotheses={} rawJsonChars={})",
                        attempt + 1,
                        hyps.size(),
                        raw.length());
                return hyps;
            } catch (JsonProcessingException | IllegalArgumentException e) {
                lastError = e;
                log.warn(
                        "Hypothesis generation: parse/validation failed attempt {} — {}",
                        attempt + 1,
                        e.toString());
            }
        }
        log.error("Hypothesis generation: exhausted retries", lastError);
        throw new IllegalStateException("Hypothesis generation failed after retry — model output was not usable JSON", lastError);
    }

    private String buildUserPayload(String researchQuestion, List<Map<String, Object>> claims)
            throws JsonProcessingException {
        ArrayNode arr = objectMapper.valueToTree(claims);
        ObjectNode root = objectMapper.createObjectNode();
        root.put("research_question", researchQuestion);
        root.set("claims", arr);
        return objectMapper.writeValueAsString(root);
    }

    private List<HypothesisResponse.ValidatedHypothesis> parseHypotheses(String raw) throws JsonProcessingException {
        JsonNode root = jsonParser.parseTree(raw);
        JsonNode hyps = root.get("hypotheses");
        if (hyps == null || !hyps.isArray()) {
            throw new IllegalArgumentException("Missing hypotheses array");
        }
        List<HypothesisResponse.ValidatedHypothesis> out = new ArrayList<>();
        for (JsonNode node : hyps) {
            HypothesisResponse.ValidatedHypothesis h = HypothesisNodeMapper.toValidated(node);
            if (h.statement().isBlank() || h.scope().isBlank()) {
                log.debug("Hypothesis generation: skipped one candidate (blank statement or scope)");
                continue;
            }
            out.add(h);
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("Model returned no usable hypotheses");
        }
        return out;
    }
}

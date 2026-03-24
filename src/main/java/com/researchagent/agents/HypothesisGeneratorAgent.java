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
import com.researchagent.domain.DomainProfile;
import com.researchagent.hypothesis.HypothesisGrounding;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
            String researchQuestion, List<Map<String, Object>> claims, DomainProfile domain) {
        if (claims == null || claims.isEmpty()) {
            log.info("Hypothesis generation: skipped (no claims)");
            return List.of();
        }
        log.info("Hypothesis generation: starting (claimRows={})", claims.size());

        final String userPayload;
        try {
            userPayload = buildUserPayload(researchQuestion, claims, domain);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize claims for hypothesis generation", e);
        }

        Exception lastError = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
            try {
                String raw = structuredLlm.completeJson(PromptCatalog.HYPOTHESIS_GENERATION, user);
                List<HypothesisResponse.ValidatedHypothesis> hyps = parseAndGroundHypotheses(raw, claims);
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

    private String buildUserPayload(String researchQuestion, List<Map<String, Object>> claims, DomainProfile domain)
            throws JsonProcessingException {
        ArrayNode arr = objectMapper.valueToTree(claims);
        ArrayNode registry = buildClaimRegistry(claims);
        ObjectNode root = objectMapper.createObjectNode();
        root.put("research_question", researchQuestion);
        root.set("domain_terms", objectMapper.valueToTree(domain.domainTerms()));
        root.put("domain_label", domain.domainLabel() == null ? "" : domain.domainLabel());
        root.set("claims", arr);
        root.set("claim_registry", registry);
        return objectMapper.writeValueAsString(root);
    }

    @SuppressWarnings("unchecked")
    private ArrayNode buildClaimRegistry(List<Map<String, Object>> claims) {
        ArrayNode reg = objectMapper.createArrayNode();
        for (Map<String, Object> row : claims) {
            String pid = (String) row.get("paper_id");
            Object rawClaims = row.get("claims");
            if (!(rawClaims instanceof List<?> list) || pid == null) {
                continue;
            }
            int i = 0;
            for (Object c : list) {
                if (!(c instanceof String claimText) || claimText.isBlank()) {
                    i++;
                    continue;
                }
                ObjectNode o = objectMapper.createObjectNode();
                o.put("ref", pid + "#" + i);
                o.put("paper_id", pid);
                o.put("claim_index", i);
                o.put("claim", claimText);
                reg.add(o);
                i++;
            }
        }
        return reg;
    }

    private List<HypothesisResponse.ValidatedHypothesis> parseAndGroundHypotheses(
            String raw, List<Map<String, Object>> claims) throws JsonProcessingException {
        Set<String> paperIds = new LinkedHashSet<>();
        for (Map<String, Object> row : claims) {
            Object pid = row.get("paper_id");
            if (pid instanceof String s) {
                paperIds.add(s);
            }
        }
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
            if (h.supporting_evidence() == null || h.supporting_evidence().size() < 2) {
                continue;
            }
            if (!HypothesisGrounding.hasCrossPaperClaimSupport(h.supporting_evidence(), paperIds)) {
                continue;
            }
            if (HypothesisGrounding.looksGenericPerformance(h)) {
                continue;
            }
            if (!HypothesisGrounding.hasMechanismLanguage(h)) {
                continue;
            }
            if (!HypothesisGrounding.isConditionallyScoped(h)) {
                continue;
            }
            out.add(h);
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("Model returned no hypotheses that pass claim grounding rules");
        }
        return out;
    }
}

package com.researchagent.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchagent.agents.prompt.PromptCatalog;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class DomainExtractor {

    private static final Logger log = LoggerFactory.getLogger(DomainExtractor.class);

    private final StructuredLlmClient structuredLlm;
    private final LlmJsonParser jsonParser;
    private final ObjectMapper objectMapper;
    private final boolean useLlm;

    public DomainExtractor(
            StructuredLlmClient structuredLlm,
            LlmJsonParser jsonParser,
            ObjectMapper objectMapper,
            @Value("${agent.domain-extraction.use-llm:true}") boolean useLlm) {
        this.structuredLlm = structuredLlm;
        this.jsonParser = jsonParser;
        this.objectMapper = objectMapper;
        this.useLlm = useLlm;
    }

    /**
     * Infers domain terms from the research question. Prefers LLM output (concepts, metrics, system context);
     * falls back to stopword-based tokens if LLM is disabled or fails.
     */
    public DomainProfile extract(String question) {
        if (question == null || question.isBlank()) {
            return DomainProfile.empty();
        }
        if (!useLlm) {
            return HeuristicDomainExtractor.fromQuestion(question);
        }
        try {
            DomainProfile fromModel = extractWithLlm(question);
            if (!fromModel.isEmpty()) {
                log.debug(
                        "Domain extraction: LLM returned {} terms (labelChars={})",
                        fromModel.domainTerms().size(),
                        fromModel.domainLabel() == null ? 0 : fromModel.domainLabel().length());
                return fromModel;
            }
        } catch (Exception e) {
            log.warn("Domain extraction: LLM path failed, heuristic fallback — {}", e.toString());
        }
        return HeuristicDomainExtractor.fromQuestion(question);
    }

    private DomainProfile extractWithLlm(String question) throws JsonProcessingException {
        ObjectNode user = objectMapper.createObjectNode();
        user.put("research_question", question);
        String userJson = objectMapper.writeValueAsString(user);
        String raw = structuredLlm.completeJson(PromptCatalog.DOMAIN_EXTRACTION, userJson);
        JsonNode root = jsonParser.parseTree(raw);
        List<String> rawTerms = LlmJsonParser.stringListAt(root, "domain_terms");
        String label = LlmJsonParser.textAt(root, "domain_label").trim();

        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String t : rawTerms) {
            if (t == null) {
                continue;
            }
            String v = t.toLowerCase(Locale.ROOT).trim();
            if (v.length() >= 2) {
                normalized.add(v);
            }
        }

        String norm = question.toLowerCase(Locale.ROOT).trim();
        if (normalized.isEmpty()) {
            return DomainProfile.empty();
        }
        return new DomainProfile(List.copyOf(normalized), norm, label);
    }
}

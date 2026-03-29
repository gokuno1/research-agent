package com.researchagent.retrieval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchagent.agents.prompt.PromptCatalog;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import com.researchagent.retrieval.model.SelectedField;
import com.researchagent.retrieval.model.SelectedSubfields;
import com.researchagent.retrieval.model.SubfieldRecord;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SubfieldSelector {

    private final StructuredLlmClient structuredLlm;
    private final LlmJsonParser jsonParser;
    private final ObjectMapper objectMapper;
    private final int maxSelectedSubfields;

    public SubfieldSelector(
            StructuredLlmClient structuredLlm,
            LlmJsonParser jsonParser,
            ObjectMapper objectMapper,
            @Value("${agent.openalex.subfield-selection-limit:2}") int maxSelectedSubfields) {
        this.structuredLlm = structuredLlm;
        this.jsonParser = jsonParser;
        this.objectMapper = objectMapper;
        this.maxSelectedSubfields = Math.max(1, maxSelectedSubfields);
    }

    public SelectedSubfields select(String question, SelectedField field, List<SubfieldRecord> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return new SelectedSubfields(List.of());
        }
        try {
            String userPayload = buildPayload(question, field, candidates);
            Exception last = null;
            for (int attempt = 0; attempt < 2; attempt++) {
                String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
                try {
                    String raw = structuredLlm.completeJson(PromptCatalog.OPENALEX_SUBFIELD_SELECTION, user);
                    return parseAndValidate(raw, candidates);
                } catch (JsonProcessingException | IllegalArgumentException e) {
                    last = e;
                }
            }
            throw new IllegalStateException("Subfield selection failed after retry", last);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to build subfield selection payload", e);
        }
    }

    private String buildPayload(String question, SelectedField field, List<SubfieldRecord> candidates)
            throws JsonProcessingException {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("question", question == null ? "" : question);
        ObjectNode selectedField = objectMapper.createObjectNode();
        selectedField.put("id", field.fieldId());
        selectedField.put("name", field.fieldName());
        selectedField.put("domain", field.domain());
        root.set("selected_field", selectedField);
        root.set("subfields", objectMapper.valueToTree(candidates));
        return objectMapper.writeValueAsString(root);
    }

    private SelectedSubfields parseAndValidate(String raw, List<SubfieldRecord> candidates) throws JsonProcessingException {
        JsonNode root = jsonParser.parseTree(raw);
        List<String> requested = LlmJsonParser.stringListAt(root, "selected_subfield_ids");
        Set<String> allowedIds = new LinkedHashSet<>();
        for (SubfieldRecord s : candidates) {
            if (s.id() != null && !s.id().isBlank()) {
                allowedIds.add(s.id().trim());
            }
        }
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (String id : requested) {
            String v = id == null ? "" : id.trim();
            if (!v.isEmpty() && allowedIds.contains(v)) {
                selected.add(v);
            }
            if (selected.size() >= maxSelectedSubfields) {
                break;
            }
        }
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("LLM did not return any valid subfield ids");
        }
        return new SelectedSubfields(List.copyOf(selected));
    }
}


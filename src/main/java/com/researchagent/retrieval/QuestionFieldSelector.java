package com.researchagent.retrieval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchagent.agents.prompt.PromptCatalog;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import com.researchagent.retrieval.model.OpenAlexField;
import com.researchagent.retrieval.model.SelectedField;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class QuestionFieldSelector {

    private final StructuredLlmClient structuredLlm;
    private final LlmJsonParser jsonParser;
    private final ObjectMapper objectMapper;

    public QuestionFieldSelector(
            StructuredLlmClient structuredLlm,
            LlmJsonParser jsonParser,
            ObjectMapper objectMapper) {
        this.structuredLlm = structuredLlm;
        this.jsonParser = jsonParser;
        this.objectMapper = objectMapper;
    }

    public SelectedField select(String question) {
        try {
            String userPayload = buildPayload(question, OpenAlexFieldCatalog.fields());
            Exception last = null;
            for (int attempt = 0; attempt < 2; attempt++) {
                String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
                try {
                    String raw = structuredLlm.completeJson(PromptCatalog.OPENALEX_FIELD_SELECTION, user);
                    return parseAndValidate(raw, OpenAlexFieldCatalog.fields());
                } catch (JsonProcessingException | IllegalArgumentException e) {
                    last = e;
                }
            }
            throw new IllegalStateException("Field selection failed after retry", last);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to build field selection payload", e);
        }
    }

    private String buildPayload(String question, List<OpenAlexField> fields) throws JsonProcessingException {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("question", question == null ? "" : question);
        root.set("fields", objectMapper.valueToTree(fields));
        return objectMapper.writeValueAsString(root);
    }

    private SelectedField parseAndValidate(String raw, List<OpenAlexField> fields) throws JsonProcessingException {
        JsonNode root = jsonParser.parseTree(raw);
        int fieldId = root.path("field_id").asInt(-1);
        String fieldName = LlmJsonParser.textAt(root, "field_name").trim();
        String domain = LlmJsonParser.textAt(root, "domain").trim();

        for (OpenAlexField allowed : fields) {
            if (allowed.id() == fieldId
                    && allowed.name().equals(fieldName)
                    && allowed.domain().equals(domain)) {
                return new SelectedField(fieldId, fieldName, domain);
            }
        }
        throw new IllegalArgumentException("LLM selected field not in allowed catalog");
    }
}


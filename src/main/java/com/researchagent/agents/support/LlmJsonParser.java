package com.researchagent.agents.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class LlmJsonParser {

    private final ObjectMapper objectMapper;

    public LlmJsonParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public JsonNode parseTree(String rawModelOutput) throws JsonProcessingException {
        String stripped = stripCodeFences(rawModelOutput == null ? "" : rawModelOutput.trim());
        return objectMapper.readTree(stripped);
    }

    static String stripCodeFences(String text) {
        String s = text;
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            if (firstNl >= 0) {
                int close = s.lastIndexOf("```");
                if (close > firstNl) {
                    s = s.substring(firstNl + 1, close).trim();
                }
            }
        }
        return s;
    }

    public static String textAt(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return "";
        }
        return node.get(field).asText("");
    }

    public static List<String> stringListAt(JsonNode node, String field) {
        List<String> out = new ArrayList<>();
        if (node == null || !node.has(field) || !node.get(field).isArray()) {
            return out;
        }
        for (JsonNode item : node.get(field)) {
            if (item != null && !item.isNull()) {
                String v = item.asText("").trim();
                if (!v.isEmpty()) {
                    out.add(v);
                }
            }
        }
        return out;
    }

    public static double doubleAt(JsonNode node, String field, double defaultValue) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return defaultValue;
        }
        return node.get(field).asDouble(defaultValue);
    }
}

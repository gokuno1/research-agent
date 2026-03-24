package com.researchagent.agents;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchagent.agents.prompt.PromptCatalog;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import com.researchagent.retrieval.model.PaperRecord;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ClaimExtractionAgent {

    private static final Logger log = LoggerFactory.getLogger(ClaimExtractionAgent.class);

    private static final int ABSTRACT_CAP = 8000;

    private final StructuredLlmClient structuredLlm;
    private final LlmJsonParser jsonParser;
    private final ObjectMapper objectMapper;

    public ClaimExtractionAgent(
            StructuredLlmClient structuredLlm,
            LlmJsonParser jsonParser,
            ObjectMapper objectMapper) {
        this.structuredLlm = structuredLlm;
        this.jsonParser = jsonParser;
        this.objectMapper = objectMapper;
    }

    public List<Map<String, Object>> extractClaims(String researchQuestion, List<PaperRecord> papers) {
        if (papers == null || papers.isEmpty()) {
            log.info("Claim extraction: skipped (no papers)");
            return List.of();
        }
        log.info("Claim extraction: starting (papers={})", papers.size());

        final String userPayload;
        try {
            userPayload = buildUserJson(researchQuestion, papers);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize papers for claim extraction", e);
        }

        Exception lastError = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            String user = attempt == 0 ? userPayload : userPayload + "\n" + PromptCatalog.JSON_REPAIR_SUFFIX;
            try {
                String raw = structuredLlm.completeJson(PromptCatalog.CLAIM_EXTRACTION, user);
                List<Map<String, Object>> parsed = parseExtractions(raw, papers, researchQuestion);
                log.info(
                        "Claim extraction: success (attempt={} rows={} rawJsonChars={})",
                        attempt + 1,
                        parsed.size(),
                        raw.length());
                return parsed;
            } catch (JsonProcessingException | IllegalArgumentException e) {
                lastError = e;
                log.warn(
                        "Claim extraction: parse/model structure failed attempt {} — {}",
                        attempt + 1,
                        e.toString());
            }
        }
        log.error("Claim extraction: exhausted retries", lastError);
        throw new IllegalStateException("Claim extraction failed after retry — model output was not usable JSON", lastError);
    }

    private String buildUserJson(String researchQuestion, List<PaperRecord> papers) throws JsonProcessingException {
        ArrayNode papersNode = objectMapper.createArrayNode();
        for (PaperRecord p : papers) {
            ObjectNode o = objectMapper.createObjectNode();
            o.put("paper_id", p.paperId());
            o.put("title", p.title());
            o.put("abstract", truncate(p.abstractText(), ABSTRACT_CAP));
            papersNode.add(o);
        }
        ObjectNode root = objectMapper.createObjectNode();
        root.put("research_question", researchQuestion);
        root.set("papers", papersNode);
        return objectMapper.writeValueAsString(root);
    }

    private List<Map<String, Object>> parseExtractions(String raw, List<PaperRecord> papers, String researchQuestion)
            throws JsonProcessingException {
        JsonNode root = jsonParser.parseTree(raw);
        JsonNode extractions = resolveExtractionsArray(root);
        if (extractions == null || !extractions.isArray()) {
            String hint = structureHint(root);
            log.warn("Claim extraction: unsupported JSON shape — {}", hint);
            throw new IllegalArgumentException(
                    "Missing extractions array: expected {\"extractions\": [...]} or a top-level JSON array "
                            + "of objects with paper_id and claims. Got "
                            + hint);
        }

        Set<String> expectedIds = new HashSet<>();
        for (PaperRecord p : papers) {
            expectedIds.add(p.paperId());
        }

        Map<String, JsonNode> byPaperId = new HashMap<>();
        for (JsonNode row : extractions) {
            String pid = LlmJsonParser.textAt(row, "paper_id");
            if (!pid.isEmpty() && expectedIds.contains(pid)) {
                byPaperId.put(pid, row);
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (PaperRecord p : papers) {
            JsonNode row = byPaperId.get(p.paperId());
            if (row == null) {
                log.warn("Claim extraction: no model row for paperId={}; using fallback claim", p.paperId());
                out.add(fallbackExtraction(p, researchQuestion));
                continue;
            }
            List<String> claims = LlmJsonParser.stringListAt(row, "claims");
            if (claims.isEmpty()) {
                log.warn("Claim extraction: empty claims for paperId={}; using fallback claim", p.paperId());
                out.add(fallbackExtraction(p, researchQuestion));
                continue;
            }
            Map<String, Object> item = new HashMap<>();
            item.put("paper_id", p.paperId());
            item.put("claims", claims);
            item.put("methods", LlmJsonParser.stringListAt(row, "methods"));
            item.put("assumptions", LlmJsonParser.stringListAt(row, "assumptions"));
            item.put("results", LlmJsonParser.stringListAt(row, "results"));
            item.put("limitations", LlmJsonParser.stringListAt(row, "limitations"));
            out.add(item);
        }
        return out;
    }

    /**
     * Local models often return a bare array, wrap results in {@code "data"}, or vary key casing.
     * Accept several common shapes so extraction does not fail on formatting alone.
     */
    private static JsonNode resolveExtractionsArray(JsonNode root) {
        if (root == null || root.isNull()) {
            return null;
        }
        if (root.isArray()) {
            return root;
        }
        if (!root.isObject()) {
            return null;
        }
        JsonNode direct = root.get("extractions");
        if (direct != null && direct.isArray()) {
            return direct;
        }
        var it = root.fields();
        while (it.hasNext()) {
            var e = it.next();
            if (e.getKey().equalsIgnoreCase("extractions") && e.getValue().isArray()) {
                return e.getValue();
            }
        }
        for (String alt : List.of("extraction", "data", "results", "papers", "output", "items")) {
            JsonNode node = root.get(alt);
            if (node != null && node.isArray()) {
                return node;
            }
        }
        it = root.fields();
        while (it.hasNext()) {
            var e = it.next();
            JsonNode v = e.getValue();
            if (v.isArray() && v.size() > 0 && v.get(0).isObject() && v.get(0).has("paper_id")) {
                return v;
            }
        }
        return null;
    }

    private static String structureHint(JsonNode root) {
        if (root == null || root.isNull()) {
            return "null root";
        }
        if (root.isArray()) {
            return "root is array length=" + root.size() + " (expected nested under key extraction in some models — supported)";
        }
        if (root.isObject()) {
            List<String> keys = new ArrayList<>();
            root.fieldNames().forEachRemaining(keys::add);
            String preview = keys.isEmpty() ? "{}" : keys.toString();
            return "object keys=" + preview + " (no usable array found)";
        }
        return "node type=" + root.getNodeType().name().toLowerCase(Locale.ROOT);
    }

    private Map<String, Object> fallbackExtraction(PaperRecord paper, String researchQuestion) {
        Map<String, Object> item = new HashMap<>();
        item.put("paper_id", paper.paperId());
        item.put(
                "claims",
                List.of("Work identified as "
                        + paper.paperId()
                        + " (\"" + paper.title() + "\") is relevant corpus evidence for the question: "
                        + researchQuestion));
        item.put("methods", List.of());
        item.put("assumptions", List.of());
        item.put("results", List.of());
        item.put("limitations", List.of());
        return item;
    }

    private static String truncate(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text == null ? "" : text;
        }
        return text.substring(0, maxChars);
    }
}

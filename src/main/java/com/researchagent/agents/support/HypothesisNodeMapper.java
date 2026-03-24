package com.researchagent.agents.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.researchagent.api.dto.HypothesisResponse;
import java.util.List;

public final class HypothesisNodeMapper {

    private HypothesisNodeMapper() {
    }

    public static HypothesisResponse.ValidatedHypothesis toValidated(JsonNode n) {
        return toValidated(n, null);
    }

    /**
     * @param fallback when non-null, used to fill missing numeric or empty failure_conditions
     */
    public static HypothesisResponse.ValidatedHypothesis toValidated(JsonNode n, HypothesisResponse.ValidatedHypothesis fallback) {
        String statement = LlmJsonParser.textAt(n, "statement");
        String scope = LlmJsonParser.textAt(n, "scope");
        double conf = LlmJsonParser.doubleAt(n, "confidence_score", fallback != null ? fallback.confidence_score() : 0.55);
        conf = Math.max(0.0, Math.min(1.0, conf));

        List<String> supporting = LlmJsonParser.stringListAt(n, "supporting_evidence");
        List<String> contradictions = LlmJsonParser.stringListAt(n, "contradictions");
        List<String> predictions = LlmJsonParser.stringListAt(n, "testable_predictions");
        List<String> failures = LlmJsonParser.stringListAt(n, "failure_conditions");

        if (failures.isEmpty()) {
            if (fallback != null && fallback.failure_conditions() != null && !fallback.failure_conditions().isEmpty()) {
                failures = fallback.failure_conditions();
            } else {
                failures = List.of("Results contradicting the stated predictions under the declared scope would weaken this hypothesis");
            }
        }

        if (supporting.isEmpty() && fallback != null && fallback.supporting_evidence() != null) {
            supporting = fallback.supporting_evidence();
        }
        if (predictions.isEmpty() && fallback != null && fallback.testable_predictions() != null) {
            predictions = fallback.testable_predictions();
        }
        if (contradictions.isEmpty() && fallback != null && fallback.contradictions() != null) {
            contradictions = fallback.contradictions();
        }

        return new HypothesisResponse.ValidatedHypothesis(
                statement,
                scope,
                conf,
                supporting,
                contradictions,
                predictions,
                failures
        );
    }
}

package com.researchagent.schema;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class JsonSchemaValidator {

    private static final Logger log = LoggerFactory.getLogger(JsonSchemaValidator.class);

    public void validate(HypothesisResponse response) {
        if (response == null) {
            log.warn("Output validation failed: response is null");
            throw new IllegalArgumentException("Response cannot be null");
        }
        if (response.validated_hypotheses() == null || response.contradiction_clusters() == null || response.derived_research_topics() == null) {
            log.warn(
                    "Output validation failed: missing top-level key(s) hypotheses={} contradictions={} topics={}",
                    response.validated_hypotheses() == null,
                    response.contradiction_clusters() == null,
                    response.derived_research_topics() == null);
            throw new IllegalArgumentException("Response must include all top-level JSON keys");
        }

        log.debug(
                "Output validation: hypotheses={} contradictionClusters={} topics={}",
                response.validated_hypotheses().size(),
                response.contradiction_clusters().size(),
                response.derived_research_topics().size());

        response.validated_hypotheses().forEach(h -> {
            if (isBlank(h.statement()) || isBlank(h.scope())) {
                log.warn(
                        "Output validation failed: blank statement or scope (statementChars={} scopeChars={})",
                        h.statement() == null ? 0 : h.statement().length(),
                        h.scope() == null ? 0 : h.scope().length());
                throw new IllegalArgumentException("Hypothesis statement and scope are required");
            }
            if (h.supporting_evidence() == null || h.supporting_evidence().size() < 2) {
                log.warn(
                        "Output validation failed: insufficient supporting_evidence (statement preview: {})",
                        preview(h.statement(), 120));
                throw new IllegalArgumentException("Each hypothesis needs at least two evidence links");
            }
            if (h.testable_predictions() == null || h.testable_predictions().isEmpty()) {
                log.warn(
                        "Output validation failed: no testable_predictions (statement preview: {})",
                        preview(h.statement(), 120));
                throw new IllegalArgumentException("Hypothesis must include testable predictions");
            }
        });
        log.debug("Output validation: all checks passed");
    }

    private static String preview(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        String t = text.replace('\n', ' ').trim();
        if (t.length() <= maxLen) {
            return t;
        }
        return t.substring(0, maxLen) + "...";
    }

    private boolean isBlank(String value) {
        return Objects.isNull(value) || value.isBlank();
    }
}

package com.researchagent.orchestration;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class HypothesisModeGuardrails {

    private static final Logger log = LoggerFactory.getLogger(HypothesisModeGuardrails.class);

    public void enforce(List<HypothesisResponse.ValidatedHypothesis> hypotheses) {
        log.debug("Guardrails: checking {} hypotheses", hypotheses.size());
        for (int i = 0; i < hypotheses.size(); i++) {
            HypothesisResponse.ValidatedHypothesis h = hypotheses.get(i);
            String text = (h.statement() + " " + h.scope()).toLowerCase(Locale.ROOT);
            if (text.contains("step") || text.contains("implement") || text.contains("build ")) {
                log.warn(
                        "Guardrails: hypothesis mode violation at index {} (plan/build language): {}",
                        i,
                        preview(h.statement(), 160));
                throw new IllegalArgumentException("Output violates hypothesis mode");
            }
            if (h.statement().length() < 25) {
                log.warn(
                        "Guardrails: vague hypothesis at index {} (statementChars={}): {}",
                        i,
                        h.statement().length(),
                        preview(h.statement(), 160));
                throw new IllegalArgumentException("Vague hypothesis rejected");
            }
        }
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
}

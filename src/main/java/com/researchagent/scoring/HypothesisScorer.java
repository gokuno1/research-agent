package com.researchagent.scoring;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class HypothesisScorer {

    private final double evidenceWeight;
    private final double consistencyWeight;
    private final double noveltyWeight;
    private final double testabilityWeight;

    public HypothesisScorer(
            @Value("${agent.evidence-weight:0.35}") double evidenceWeight,
            @Value("${agent.consistency-weight:0.25}") double consistencyWeight,
            @Value("${agent.novelty-weight:0.2}") double noveltyWeight,
            @Value("${agent.testability-weight:0.2}") double testabilityWeight) {
        this.evidenceWeight = evidenceWeight;
        this.consistencyWeight = consistencyWeight;
        this.noveltyWeight = noveltyWeight;
        this.testabilityWeight = testabilityWeight;
    }

    public double score(HypothesisResponse.ValidatedHypothesis h, int contradictionCount) {
        double supporting = h.supporting_evidence() == null ? 0 : h.supporting_evidence().size();
        double contradicting = h.contradictions() == null ? 0 : h.contradictions().size();
        double total = Math.max(1.0, supporting + contradicting);

        double evidenceStrength = supporting / total;
        double consistency = 1.0 - ((double) contradictionCount / Math.max(1.0, total));
        double novelty = Math.min(1.0, 0.4 + (1.0 / Math.max(1.0, supporting + 1.0)));
        double testability = (h.testable_predictions() != null && !h.testable_predictions().isEmpty()) ? 1.0 : 0.0;

        double score = evidenceWeight * evidenceStrength
                + consistencyWeight * consistency
                + noveltyWeight * novelty
                + testabilityWeight * testability;
        return Math.max(0.0, Math.min(1.0, score));
    }

    public double averageScore(List<HypothesisResponse.ValidatedHypothesis> hypotheses, int contradictionCount) {
        if (hypotheses == null || hypotheses.isEmpty()) {
            return 0.0;
        }
        return hypotheses.stream().mapToDouble(h -> score(h, contradictionCount)).average().orElse(0.0);
    }
}

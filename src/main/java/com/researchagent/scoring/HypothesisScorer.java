package com.researchagent.scoring;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class HypothesisScorer {

    private final double contradictionPenaltyWeight;

    public HypothesisScorer(
            @Value("${agent.contradiction-penalty-weight:0.15}") double contradictionPenaltyWeight) {
        this.contradictionPenaltyWeight = contradictionPenaltyWeight;
    }

    /**
     * confidence = (#supporting / total_evidence) - contradiction_penalty, where total_evidence counts
     * supporting refs plus hypothesis-local contradicting notes.
     */
    public double score(HypothesisResponse.ValidatedHypothesis h, int contradictionClustersForHypothesis) {
        double supporting = h.supporting_evidence() == null ? 0 : h.supporting_evidence().size();
        double contradictingNotes = h.contradictions() == null ? 0 : h.contradictions().size();
        double totalEvidence = Math.max(1.0, supporting + contradictingNotes);
        double ratio = supporting / totalEvidence;
        double penalty = contradictionPenaltyWeight * Math.max(0, contradictionClustersForHypothesis);
        return Math.max(0.0, Math.min(1.0, ratio - penalty));
    }

    public double averageScore(List<HypothesisResponse.ValidatedHypothesis> hypotheses, int[] contradictionClustersPerHypothesis) {
        if (hypotheses == null || hypotheses.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (int i = 0; i < hypotheses.size(); i++) {
            int pen = contradictionClustersPerHypothesis != null && i < contradictionClustersPerHypothesis.length
                    ? contradictionClustersPerHypothesis[i]
                    : 0;
            sum += score(hypotheses.get(i), pen);
        }
        return sum / hypotheses.size();
    }
}

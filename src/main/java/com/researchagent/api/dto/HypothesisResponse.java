package com.researchagent.api.dto;

import java.util.List;

public record HypothesisResponse(
        List<ValidatedHypothesis> validated_hypotheses,
        List<ContradictionCluster> contradiction_clusters,
        List<DerivedResearchTopic> derived_research_topics
) {
    public record ValidatedHypothesis(
            String statement,
            String scope,
            double confidence_score,
            List<String> supporting_evidence,
            List<String> contradictions,
            List<String> testable_predictions,
            List<String> failure_conditions
    ) {
    }

    public record ContradictionCluster(String hypothesis_id, String conflict, List<String> source_papers) {
    }

    public record DerivedResearchTopic(String topic, String source_hypothesis, String reason) {
    }
}

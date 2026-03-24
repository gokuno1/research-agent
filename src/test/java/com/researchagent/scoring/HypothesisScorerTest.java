package com.researchagent.scoring;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

class HypothesisScorerTest {

    @Test
    void confidenceUsesSupportingOverTotalMinusPenalty() {
        HypothesisScorer scorer = new HypothesisScorer(0.2);
        HypothesisResponse.ValidatedHypothesis h = new HypothesisResponse.ValidatedHypothesis(
                "Throughput plateaus when bandwidth saturates",
                "memory-bound workloads",
                0.0,
                List.of("paper1#a", "paper2#b"),
                List.of("tension under NUMA"),
                List.of("If memory bandwidth increases then throughput improves after four cores"),
                List.of("compute-bound workloads"));
        // supporting 2 / (2+1) ≈ 0.667; minus 0.2 * 1 cluster
        double score = scorer.score(h, 1);
        assertTrue(score >= 0.0 && score <= 1.0);
        assertTrue(score < scorer.score(h, 0));
    }
}

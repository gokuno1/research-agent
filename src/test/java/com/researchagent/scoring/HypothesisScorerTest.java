package com.researchagent.scoring;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

class HypothesisScorerTest {

    @Test
    void computesBoundedScore() {
        HypothesisScorer scorer = new HypothesisScorer(0.35, 0.25, 0.2, 0.2);
        HypothesisResponse.ValidatedHypothesis h = new HypothesisResponse.ValidatedHypothesis(
                "Throughput plateaus when bandwidth saturates",
                "memory-bound workloads",
                0.0,
                List.of("paper1"),
                List.of(),
                List.of("If memory bandwidth increases then throughput improves after four cores"),
                List.of("compute-bound workloads"));

        double score = scorer.score(h, 0);
        assertTrue(score >= 0.0 && score <= 1.0);
    }
}

package com.researchagent.hypothesis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HypothesisGroundingTest {

    @Test
    void requiresTwoPapers() {
        assertFalse(HypothesisGrounding.hasCrossPaperClaimSupport(
                List.of("a#0", "a#1"), Set.of("a", "b")));
        assertTrue(HypothesisGrounding.hasCrossPaperClaimSupport(
                List.of("a#0", "b#1"), Set.of("a", "b")));
    }

    @Test
    void detectsGenericPerformance() {
        HypothesisResponse.ValidatedHypothesis bad = new HypothesisResponse.ValidatedHypothesis(
                "Tuning the stack improves performance in production",
                "general systems",
                0.0,
                List.of("p1#0", "p2#1"),
                List.of(),
                List.of("latency drops"),
                List.of("no change"));
        assertTrue(HypothesisGrounding.looksGenericPerformance(bad));
    }
}

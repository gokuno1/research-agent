package com.researchagent.orchestration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConvergencePolicyTest {

    @Test
    void convergesOnLowDeltaAndNoContradictions() {
        ConvergencePolicy policy = new ConvergencePolicy(0.01);
        assertTrue(policy.hasConverged(0.8, 0.805, 0));
    }

    @Test
    void doesNotConvergeWithContradictions() {
        ConvergencePolicy policy = new ConvergencePolicy(0.01);
        assertFalse(policy.hasConverged(0.8, 0.805, 1));
    }
}

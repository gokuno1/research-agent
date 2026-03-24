package com.researchagent.orchestration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ConvergencePolicy {

    private final double scoreDeltaThreshold;

    public ConvergencePolicy(@Value("${agent.score-delta-threshold:0.01}") double scoreDeltaThreshold) {
        this.scoreDeltaThreshold = scoreDeltaThreshold;
    }

    public boolean hasConverged(double previousScore, double currentScore, int newContradictions) {
        return Math.abs(currentScore - previousScore) < scoreDeltaThreshold && newContradictions == 0;
    }
}

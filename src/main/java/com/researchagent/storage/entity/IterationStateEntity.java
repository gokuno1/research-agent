package com.researchagent.storage.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "iteration_state")
public class IterationStateEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String runId;

    @Column(nullable = false)
    private int iterationIndex;

    @Column(columnDefinition = "LONGTEXT", nullable = false)
    private String payloadJson;

    @Column(nullable = false)
    private double averageScore;

    @Column(nullable = false)
    private int contradictionCount;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public String getRunId() { return runId; }
    public void setRunId(String runId) { this.runId = runId; }
    public int getIterationIndex() { return iterationIndex; }
    public void setIterationIndex(int iterationIndex) { this.iterationIndex = iterationIndex; }
    public String getPayloadJson() { return payloadJson; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
    public double getAverageScore() { return averageScore; }
    public void setAverageScore(double averageScore) { this.averageScore = averageScore; }
    public int getContradictionCount() { return contradictionCount; }
    public void setContradictionCount(int contradictionCount) { this.contradictionCount = contradictionCount; }
    public Instant getCreatedAt() { return createdAt; }
}

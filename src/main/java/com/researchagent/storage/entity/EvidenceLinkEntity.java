package com.researchagent.storage.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "evidence_link")
public class EvidenceLinkEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String runId;

    @Column(nullable = false)
    private String evidenceId;

    @Column(nullable = false)
    private String paperId;

    @Column(nullable = false)
    private String chunkId;

    @Column(nullable = false)
    private String claimType;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public void setRunId(String runId) { this.runId = runId; }
    public void setEvidenceId(String evidenceId) { this.evidenceId = evidenceId; }
    public void setPaperId(String paperId) { this.paperId = paperId; }
    public void setChunkId(String chunkId) { this.chunkId = chunkId; }
    public void setClaimType(String claimType) { this.claimType = claimType; }
}

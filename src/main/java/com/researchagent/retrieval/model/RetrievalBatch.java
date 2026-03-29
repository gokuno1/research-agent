package com.researchagent.retrieval.model;

import com.researchagent.domain.DomainProfile;
import java.util.List;

public record RetrievalBatch(List<PaperRecord> papers, DomainProfile domain) {
}

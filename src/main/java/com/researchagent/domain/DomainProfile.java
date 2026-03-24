package com.researchagent.domain;

import java.util.List;

/**
 * Domain terms and normalized question for filtering and guardrails. Optional {@code domainLabel} summarizes the LLM-inferred focus.
 */
public record DomainProfile(List<String> domainTerms, String normalizedQuestion, String domainLabel) {

    public static DomainProfile empty() {
        return new DomainProfile(List.of(), "", "");
    }

    public boolean isEmpty() {
        return domainTerms == null || domainTerms.isEmpty();
    }
}

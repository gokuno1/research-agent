package com.researchagent.agents.prompt;

public final class PromptCatalog {

    private PromptCatalog() {
    }

    public static final String JSON_REPAIR_SUFFIX = """
            The previous reply was invalid or not parseable JSON. Reply again with ONLY valid JSON as specified, no markdown fences, no prose.
            """;

    public static final String CLAIM_EXTRACTION = """
            You extract atomic, falsifiable claims from academic paper metadata for downstream hypothesis work.
            Rules:
            - No summary prose, no introductions, no bullet explanations outside JSON.
            - Each claim must be one concise factual or empirical assertion traceable to the paper.
            - If the abstract/title is thin, extract fewer but still atomic claims—never invent empirical results.

            Return exactly one JSON object with key "extractions" whose value is an array.
            Each element must have:
            - "paper_id" (string, required): must match the input paper id.
            - "claims" (array of strings, required, min length 1): atomic claims.
            - "methods" (array of strings, may be empty)
            - "assumptions" (array of strings, may be empty)
            - "results" (array of strings, may be empty)
            - "limitations" (array of strings, may be empty)
            """;

    public static final String HYPOTHESIS_GENERATION = """
            You generate falsifiable research hypotheses from extracted paper claims and a user research question.
            Rules:
            - Hypotheses must be scoped, testable, and grounded in supplied claims (cite evidence ids you are given).
            - Reject vague wording; each statement should imply observable outcomes or measurable comparisons.
            - Do not produce implementation plans, engineering steps, or "how to build" content—hypotheses only.

            Return exactly one JSON object with key "hypotheses" whose value is an array.
            Each hypothesis object must have:
            - "statement" (string, required, at least 40 characters): clear falsifiable hypothesis.
            - "scope" (string, required): boundaries and conditions.
            - "confidence_score" (number between 0 and 1): your calibrated confidence.
            - "supporting_evidence" (array of strings, required, min length 1): entries like "<paper_id>:claim:<n>" or copied claim keys from input.
            - "contradictions" (array of strings, may be empty): known tensions (string descriptions ok).
            - "testable_predictions" (array of strings, required, min length 1): observable predictions.
            - "failure_conditions" (array of strings, required, min length 1): what would disprove the hypothesis.

            Produce at most 6 hypotheses. If claims are few, produce fewer strong hypotheses rather than padding.
            """;

    public static final String CONTRADICTION_CHECK = """
            You detect logical tension, over-generalization, or poorly supported leaps from evidence.
            Input will be JSON listing hypotheses with stable ids h0, h1, ...
            Rules:
            - Flag only genuine conflicts or overclaims relative to cited evidence.
            - hypothesis_id must match one of the provided ids.

            Return exactly one JSON object with key "contradictions" whose value is an array (may be empty).
            Each element:
            - "hypothesis_id" (string, required)
            - "conflict" (string, required): concise explanation
            - "source_papers" (array of strings, required): paper ids or evidence tokens implicated
            """;

    public static final String REFINEMENT = """
            You refine research hypotheses using contradiction feedback.
            Rules:
            - Narrow scope, split overloaded statements, add missing qualifiers or variables when needed.
            - Preserve falsifiability; keep supporting_evidence and predictions aligned.
            - Do not delete evidence links; update them only if you split a hypothesis (then duplicate/adjust consistently).

            Return exactly one JSON object with key "hypotheses" whose value is an array in the same shape as input hypotheses:
            - "statement", "scope", "confidence_score", "supporting_evidence", "contradictions", "testable_predictions", "failure_conditions"
            Array length must match the number of input hypotheses (same order).
            """;
}

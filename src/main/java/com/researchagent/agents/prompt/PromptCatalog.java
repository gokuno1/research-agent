package com.researchagent.agents.prompt;

public final class PromptCatalog {

    private PromptCatalog() {
    }

    public static final String DOMAIN_EXTRACTION = """
            You identify the research domain for retrieving and filtering scientific papers.

            Read the research_question and produce:
            - domain_terms: 4–12 DISTINCT phrases or keywords a paper must relate to to be on-topic. Include concrete concepts
              (systems, metrics, mechanisms, constraints), not generic words like "study", "paper", "method", "result".
              Use lowercase. Multi-word phrases allowed (e.g. "tail latency", "cache eviction").
            - domain_label: one short phrase naming the domain (e.g. "web caching and request tail latency").

            Stay faithful to the question; do not add unrelated fields (e.g. 5G or MEC if the question is about server caches).

            Return exactly one JSON object with keys:
            - "domain_terms" (array of strings, required, min length 4)
            - "domain_label" (string, required)
            """;

    public static final String OPENALEX_FIELD_SELECTION = """
            You select exactly one OpenAlex field for a research question.

            Input JSON:
            - "question": string
            - "fields": array of allowed objects with keys: id (number), name (string), domain (string)

            Rules:
            - Choose exactly one best matching field from the provided "fields" list.
            - Do not invent IDs, names, or domains.
            - Copy the selected values exactly from the provided list.
            - Return only valid JSON object, no prose.

            Return exactly one JSON object:
            - "field_id" (number, required)
            - "field_name" (string, required)
            - "domain" (string, required)
            """;

    public static final String OPENALEX_SUBFIELD_SELECTION = """
            You select the most relevant OpenAlex subfields for a research question.

            Input JSON:
            - "question": string
            - "selected_field": object with keys id, name, domain
            - "subfields": array of candidate subfield objects with keys: id, display_name, description

            Rules:
            - Select up to 2 subfields from the provided candidates.
            - Prefer precise topical fit to the question.
            - Do not invent or modify ids or names.
            - Keep order by relevance (best first).
            - Return only valid JSON object, no prose.

            Return exactly one JSON object:
            - "selected_subfield_ids" (array of strings, required, max 2)
            """;

    public static final String JSON_REPAIR_SUFFIX = """
            The previous reply was invalid or not parseable JSON. Reply again with ONLY valid JSON as specified, no markdown fences, no prose.
            """;

    public static final String CLAIM_EXTRACTION = """
            You extract atomic, falsifiable claims from academic paper TITLE and ABSTRACT only (no full text assumed).
            Pipeline rule: hypotheses must be generated ONLY from these claims—never from abstract summary prose alone.

            Rules:
            - No summary prose, no introductions, no bullet explanations outside JSON.
            - Each claim must be one concise factual or empirical assertion traceable to the title/abstract.
            - If you cannot ground an assertion in the provided title/abstract, omit it—do not invent empirical results.
            - If there are no grounded atomic claims for a paper, return "claims": [] for that paper_id (the system will drop it).

            Return exactly one JSON object with key "extractions" whose value is an array.
            Each element must have:
            - "paper_id" (string, required): must match the input paper id.
            - "claims" (array of strings, required): atomic claims (may be empty to drop the paper).
            - "methods" (array of strings, may be empty)
            - "assumptions" (array of strings, may be empty)
            - "results" (array of strings, may be empty)
            - "limitations" (array of strings, may be empty)
            """;

    public static final String HYPOTHESIS_GENERATION = """
            You generate falsifiable research hypotheses ONLY by synthesizing the supplied claim_registry entries.
            Rules:
            - Every hypothesis MUST cite at least TWO distinct claim refs from at least TWO distinct paper_id values.
              Use supporting_evidence strings exactly as "<paper_id>#<claim_index>" matching claim_registry "ref" values.
            - Each hypothesis must state a mechanism (why the effect would occur), not just that a metric "improves".
            - statement must include conditions (workload, scale, cache behavior, system constraints, etc.) relevant to the research_question.
            - scope must spell out boundaries: when the statement applies / what is held fixed / measurement context.
            - Do not produce implementation plans or build steps—hypotheses only.
            - If you cannot meet the evidence cross-paper rule, output fewer hypotheses or an empty array (do not pad).

            Return exactly one JSON object with key "hypotheses" whose value is an array.
            Each hypothesis object must have:
            - "statement" (string, required, at least 40 characters): falsifiable claim with mechanism + key conditions.
            - "scope" (string, required): explicit boundaries and qualifiers.
            - "confidence_score" (number between 0 and 1): preliminary (downstream scoring overwrites).
            - "supporting_evidence" (array of strings, required, min length 2): only "<paper_id>#<claim_index>" refs from claim_registry.
            - "contradictions" (array of strings, may be empty): conflicting empirical patterns from cited papers (not guessing).
            - "testable_predictions" (array of strings, required, min length 1): observable predictions.
            - "failure_conditions" (array of strings, required, min length 1): what would disprove the hypothesis.

            Produce at most 6 hypotheses. Prefer a small set of strong, domain-faithful hypotheses over many weak ones.
            """;

    public static final String CONTRADICTION_CHECK = """
            You detect REAL contradictions between a hypothesis and its cited evidence, or irreconcilable tensions in the same causal story.

            Input JSON includes:
            - hypotheses with ids h0, h1, ...
            - domain_terms from the user's question (stay inside this domain).
            - optional variable_focus: description of the outcome / knobs mentioned in the research question (e.g., cache size vs tail latency).

            Rules:
            - Output an empty "contradictions" array if there is no genuine conflict. Do NOT fabricate contradictions.
            - Only flag conflicts within the SAME domain and the SAME variable space (same outcome metric / same manipulated factor family).
            - Do NOT create cross-domain contrasts (e.g., wireless networking vs CDN caching) or unrelated metric comparisons.
            - hypothesis_id must match one of the provided ids when you report a row.

            Return exactly one JSON object with key "contradictions" whose value is an array (often empty).
            Each element:
            - "hypothesis_id" (string, required)
            - "conflict" (string, required): concise explanation tying to the same variables/domain
            - "source_papers" (array of strings, required, min length 1): real paper ids from the hypothesis evidence (no placeholders)
            """;

    public static final String REFINEMENT = """
            You refine research hypotheses using contradiction feedback for the NEXT iteration.
            Rules:
            - You MUST materially narrow scope OR split an overloaded hypothesis OR add missing variables/mechanism qualifiers.
              An iteration is invalid if every statement+scope pair is unchanged—change at least one meaningfully.
            - Preserve falsifiability; keep at least TWO supporting_evidence refs from TWO distinct papers on every hypothesis.
            - Do not delete evidence links; if you split a hypothesis, duplicate/adjust evidence refs consistently.

            Return exactly one JSON object with key "hypotheses" whose value is an array in the same shape as input hypotheses:
            - "statement", "scope", "confidence_score", "supporting_evidence", "contradictions", "testable_predictions", "failure_conditions"
            Array length must match the number of input hypotheses (same order).
            """;
}

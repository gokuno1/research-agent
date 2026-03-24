package com.researchagent.orchestration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchagent.agents.ClaimExtractionAgent;
import com.researchagent.agents.ContradictionAgent;
import com.researchagent.agents.HypothesisGeneratorAgent;
import com.researchagent.agents.RefinementAgent;
import com.researchagent.api.dto.HypothesisResponse;
import com.researchagent.domain.DomainExtractor;
import com.researchagent.domain.DomainProfile;
import com.researchagent.retrieval.PaperIngestionService;
import com.researchagent.retrieval.model.PaperRecord;
import com.researchagent.schema.JsonSchemaValidator;
import com.researchagent.scoring.HypothesisScorer;
import com.researchagent.storage.entity.IterationStateEntity;
import com.researchagent.storage.repo.IterationStateRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class LoopController {

    private static final Logger log = LoggerFactory.getLogger(LoopController.class);

    private final PaperIngestionService ingestionService;
    private final ClaimExtractionAgent claimExtractionAgent;
    private final HypothesisGeneratorAgent hypothesisGeneratorAgent;
    private final ContradictionAgent contradictionAgent;
    private final RefinementAgent refinementAgent;
    private final HypothesisScorer scorer;
    private final ConvergencePolicy convergencePolicy;
    private final HypothesisModeGuardrails guardrails;
    private final HypothesisRejectionLayer hypothesisRejectionLayer;
    private final DomainExtractor domainExtractor;
    private final IterationStateRepository iterationStateRepository;
    private final JsonSchemaValidator validator;
    private final ObjectMapper objectMapper;
    private final int defaultMaxIterations;
    private final int hypothesisMinIterations;

    public LoopController(
            PaperIngestionService ingestionService,
            ClaimExtractionAgent claimExtractionAgent,
            HypothesisGeneratorAgent hypothesisGeneratorAgent,
            ContradictionAgent contradictionAgent,
            RefinementAgent refinementAgent,
            HypothesisScorer scorer,
            ConvergencePolicy convergencePolicy,
            HypothesisModeGuardrails guardrails,
            HypothesisRejectionLayer hypothesisRejectionLayer,
            DomainExtractor domainExtractor,
            IterationStateRepository iterationStateRepository,
            JsonSchemaValidator validator,
            ObjectMapper objectMapper,
            @Value("${agent.max-iterations:5}") int defaultMaxIterations,
            @Value("${agent.hypothesis-min-iterations:2}") int hypothesisMinIterations) {
        this.ingestionService = ingestionService;
        this.claimExtractionAgent = claimExtractionAgent;
        this.hypothesisGeneratorAgent = hypothesisGeneratorAgent;
        this.contradictionAgent = contradictionAgent;
        this.refinementAgent = refinementAgent;
        this.scorer = scorer;
        this.convergencePolicy = convergencePolicy;
        this.guardrails = guardrails;
        this.hypothesisRejectionLayer = hypothesisRejectionLayer;
        this.domainExtractor = domainExtractor;
        this.iterationStateRepository = iterationStateRepository;
        this.validator = validator;
        this.objectMapper = objectMapper;
        this.defaultMaxIterations = defaultMaxIterations;
        this.hypothesisMinIterations = Math.max(2, hypothesisMinIterations);
    }

    public HypothesisResponse run(String question, Integer requestedIterations) {
        int maxIterations = requestedIterations == null ? defaultMaxIterations : requestedIterations;
        String runId = UUID.randomUUID().toString();
        MDC.put("runId", runId);
        try {
            log.info(
                    "Pipeline start: runId={}, requestedMaxIterations={}, defaultMaxIterations={}, questionChars={}",
                    runId,
                    requestedIterations,
                    defaultMaxIterations,
                    question == null ? 0 : question.length());

            DomainProfile domain = domainExtractor.extract(question);

            double previousScore = 0.0;
            List<HypothesisResponse.ValidatedHypothesis> latestHypotheses = new ArrayList<>();
            List<HypothesisResponse.ContradictionCluster> latestContradictions = new ArrayList<>();
            Set<String> latestClaimPaperIds = new HashSet<>();
            String previousRefinementSignature = null;

            for (int i = 0; i < maxIterations; i++) {
                log.info("Iteration {}/{}: retrieval + ingest starting", i + 1, maxIterations);
                long t0 = System.nanoTime();
                List<PaperRecord> papers = ingestionService.retrieveAndIngest(question, domain);
                log.info(
                        "Iteration {}/{}: retrieval done in {} ms (papers={})",
                        i + 1,
                        maxIterations,
                        msSince(t0),
                        papers.size());

                t0 = System.nanoTime();
                log.info("Iteration {}/{}: claim extraction starting", i + 1, maxIterations);
                List<Map<String, Object>> claims = claimExtractionAgent.extractClaims(question, papers);
                latestClaimPaperIds = claims.stream()
                        .map(row -> (String) row.get("paper_id"))
                        .filter(id -> id != null && !id.isBlank())
                        .collect(Collectors.toCollection(HashSet::new));
                log.info(
                        "Iteration {}/{}: claim extraction done in {} ms (paperRows={})",
                        i + 1,
                        maxIterations,
                        msSince(t0),
                        claims.size());

                t0 = System.nanoTime();
                log.info("Iteration {}/{}: hypothesis generation starting", i + 1, maxIterations);
                List<HypothesisResponse.ValidatedHypothesis> hypotheses =
                        hypothesisGeneratorAgent.generate(question, claims, domain);
                log.info(
                        "Iteration {}/{}: hypothesis generation done in {} ms (count={})",
                        i + 1,
                        maxIterations,
                        msSince(t0),
                        hypotheses.size());

                t0 = System.nanoTime();
                log.info("Iteration {}/{}: contradiction detection starting", i + 1, maxIterations);
                List<HypothesisResponse.ContradictionCluster> contradictions =
                        contradictionAgent.detect(hypotheses, domain);
                log.info(
                        "Iteration {}/{}: contradiction detection done in {} ms (clusters={})",
                        i + 1,
                        maxIterations,
                        msSince(t0),
                        contradictions.size());

                t0 = System.nanoTime();
                log.info("Iteration {}/{}: refinement starting", i + 1, maxIterations);
                List<HypothesisResponse.ValidatedHypothesis> refined =
                        refinementAgent.refine(question, hypotheses, contradictions);
                log.info(
                        "Iteration {}/{}: refinement done in {} ms (hypotheses={})",
                        i + 1,
                        maxIterations,
                        msSince(t0),
                        refined.size());

                if (!refined.isEmpty()) {
                    String sig = refinementSignature(refined);
                    if (i >= hypothesisMinIterations - 1
                            && i > 0
                            && previousRefinementSignature != null
                            && sig.equals(previousRefinementSignature)) {
                        throw new IllegalStateException(
                                "Hypothesis refinement produced identical output across iterations; pipeline refuses repeated weak refinement");
                    }
                    previousRefinementSignature = sig;
                }

                int[] penalties = contradictionPenalties(contradictions, refined.size());
                double avgScore = scorer.averageScore(refined, penalties);
                log.info(
                        "Iteration {}/{}: scoring averageScore={} contradictionCount={} (previousScore={})",
                        i + 1,
                        maxIterations,
                        avgScore,
                        contradictions.size(),
                        previousScore);
                persistIteration(runId, i, refined, contradictions, avgScore);

                latestHypotheses = refined;
                latestContradictions = contradictions;

                boolean allowEarlyStop = i >= hypothesisMinIterations - 1;
                if (allowEarlyStop
                        && convergencePolicy.hasConverged(previousScore, avgScore, contradictions.size())) {
                    log.info(
                            "Iteration {}/{}: convergence reached; stopping loop (avgScore={}, contradictions={})",
                            i + 1,
                            maxIterations,
                            avgScore,
                            contradictions.size());
                    break;
                }
                previousScore = avgScore;
            }

            List<HypothesisResponse.ValidatedHypothesis> filtered =
                    hypothesisRejectionLayer.apply(domain, latestClaimPaperIds, latestHypotheses);

            List<HypothesisResponse.ContradictionCluster> finalContradictions =
                    contradictionAgent.detect(filtered, domain);

            int[] finalPenalties = contradictionPenalties(finalContradictions, filtered.size());
            log.info(
                    "Final assembly: filtered hypotheses={}, final contradiction clusters={}",
                    filtered.size(),
                    finalContradictions.size());

            List<HypothesisResponse.ValidatedHypothesis> scored = new ArrayList<>();
            for (int j = 0; j < filtered.size(); j++) {
                HypothesisResponse.ValidatedHypothesis h = filtered.get(j);
                int p = j < finalPenalties.length ? finalPenalties[j] : 0;
                scored.add(new HypothesisResponse.ValidatedHypothesis(
                        h.statement(),
                        h.scope(),
                        scorer.score(h, p),
                        h.supporting_evidence(),
                        h.contradictions(),
                        h.testable_predictions(),
                        h.failure_conditions()));
            }

            HypothesisResponse response = new HypothesisResponse(
                    scored, finalContradictions, deriveResearchTopics(scored));

            log.info("Guardrails enforcement starting (hypotheses={})", scored.size());
            guardrails.enforce(scored);
            log.info("JSON schema validation starting");
            validator.validate(response);
            log.info("Pipeline completed successfully for runId={}", runId);
            return response;
        } finally {
            MDC.remove("runId");
        }
    }

    private static int[] contradictionPenalties(
            List<HypothesisResponse.ContradictionCluster> clusters, int hypothesisCount) {
        int[] c = new int[Math.max(0, hypothesisCount)];
        for (HypothesisResponse.ContradictionCluster cl : clusters) {
            String hid = cl.hypothesis_id();
            if (hid == null || !hid.matches("^h\\d+$")) {
                continue;
            }
            try {
                int idx = Integer.parseInt(hid.substring(1));
                if (idx >= 0 && idx < c.length) {
                    c[idx]++;
                }
            } catch (NumberFormatException ignored) {
                // skip malformed id
            }
        }
        return c;
    }

    private static String refinementSignature(List<HypothesisResponse.ValidatedHypothesis> hyps) {
        return hyps.stream()
                .map(h -> h.statement() + "\u001f" + h.scope())
                .sorted()
                .collect(Collectors.joining("\u001e"));
    }

    private static long msSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private void persistIteration(
            String runId,
            int iteration,
            List<HypothesisResponse.ValidatedHypothesis> hypotheses,
            List<HypothesisResponse.ContradictionCluster> contradictions,
            double averageScore) {
        IterationStateEntity entity = new IterationStateEntity();
        entity.setRunId(runId);
        entity.setIterationIndex(iteration);
        entity.setAverageScore(averageScore);
        entity.setContradictionCount(contradictions.size());
        entity.setPayloadJson(toJson(Map.of("hypotheses", hypotheses, "contradictions", contradictions)));
        iterationStateRepository.save(entity);
        log.debug(
                "Persisted iteration: runId={} iterationIndex={} avgScore={} contradictionCount={}",
                runId,
                iteration,
                averageScore,
                contradictions.size());
    }

    private List<HypothesisResponse.DerivedResearchTopic> deriveResearchTopics(
            List<HypothesisResponse.ValidatedHypothesis> hypotheses) {
        return hypotheses.stream()
                .map(h -> {
                    String stmt = h.statement();
                    String topic = stmt.length() > 140 ? stmt.substring(0, 137) + "…" : stmt;
                    String reason = h.confidence_score() < 0.55 ? "below mid-range confidence" : "evidence-supported angle";
                    return new HypothesisResponse.DerivedResearchTopic(topic, h.statement(), reason);
                })
                .toList();
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }
}

package com.researchagent.api;

import com.researchagent.api.dto.HypothesisResponse;
import com.researchagent.api.dto.InvestigationRequest;
import com.researchagent.api.validation.InputGuard;
import com.researchagent.orchestration.LoopController;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/hypotheses")
public class HypothesisController {

    private static final Logger log = LoggerFactory.getLogger(HypothesisController.class);

    private final InputGuard inputGuard;
    private final LoopController loopController;

    public HypothesisController(InputGuard inputGuard, LoopController loopController) {
        this.inputGuard = inputGuard;
        this.loopController = loopController;
    }

    @PostMapping
    public ResponseEntity<HypothesisResponse> generate(@Valid @RequestBody InvestigationRequest request) {
        String q = request.question();
        log.info(
                "POST /api/hypotheses: accepted (questionChars={}, maxIterations={})",
                q.length(),
                request.maxIterations());
        log.debug("POST /api/hypotheses: question={}", q);
        inputGuard.validateQuestionSpace(q);
        HypothesisResponse response = loopController.run(q, request.maxIterations());
        log.info(
                "POST /api/hypotheses: completed (validatedHypotheses={}, contradictionClusters={})",
                response.validated_hypotheses().size(),
                response.contradiction_clusters().size());
        return ResponseEntity.ok(response);
    }
}

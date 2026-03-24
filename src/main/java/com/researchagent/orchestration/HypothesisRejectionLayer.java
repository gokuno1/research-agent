package com.researchagent.orchestration;

import com.researchagent.api.dto.HypothesisResponse;
import com.researchagent.domain.DomainProfile;
import com.researchagent.hypothesis.HypothesisGrounding;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Final pass: drop weak, off-domain, or duplicate hypotheses (prefer fewer, higher-quality outputs).
 */
@Component
public class HypothesisRejectionLayer {

    private static final Logger log = LoggerFactory.getLogger(HypothesisRejectionLayer.class);

    private static final Pattern OFF_TOPIC_SIGNALS = Pattern.compile(
            "\\b(5g|lte|mec|mobile edge computing|ran\\b|cellular network)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern DOMAIN_CACHE_SERVING = Pattern.compile(
            "\\b(cache|caching|tail latency|serving|hit rate|eviction|working set|cdn|memory)\\b",
            Pattern.CASE_INSENSITIVE);

    public List<HypothesisResponse.ValidatedHypothesis> apply(
            DomainProfile domain,
            Set<String> knownPaperIds,
            List<HypothesisResponse.ValidatedHypothesis> hypotheses) {
        if (hypotheses == null || hypotheses.isEmpty()) {
            return List.of();
        }
        List<HypothesisResponse.ValidatedHypothesis> pass1 = new ArrayList<>();
        for (HypothesisResponse.ValidatedHypothesis h : hypotheses) {
            if (h.supporting_evidence() == null || h.supporting_evidence().size() < 2) {
                log.debug("Rejection: <2 evidence sources");
                continue;
            }
            if (!HypothesisGrounding.hasCrossPaperClaimSupport(h.supporting_evidence(), knownPaperIds)) {
                log.debug("Rejection: not linked to >=2 papers");
                continue;
            }
            if (!HypothesisGrounding.isConditionallyScoped(h)) {
                log.debug("Rejection: scope lacks conditions");
                continue;
            }
            if (!HypothesisGrounding.hasMechanismLanguage(h)) {
                log.debug("Rejection: no mechanism language");
                continue;
            }
            if (HypothesisGrounding.looksGenericPerformance(h)) {
                log.debug("Rejection: generic performance claim");
                continue;
            }
            if (isOutOfDomain(domain, h)) {
                log.debug("Rejection: out-of-domain ant signal");
                continue;
            }
            pass1.add(h);
        }
        return dedupe(pass1);
    }

    private static boolean isOutOfDomain(DomainProfile domain, HypothesisResponse.ValidatedHypothesis h) {
        String blob = (h.statement() + " " + h.scope()).toLowerCase(Locale.ROOT);
        boolean querySuggestsCacheServing =
                DOMAIN_CACHE_SERVING.matcher(domain.normalizedQuestion()).find();
        if (querySuggestsCacheServing && OFF_TOPIC_SIGNALS.matcher(blob).find()) {
            if (!DOMAIN_CACHE_SERVING.matcher(blob).find()) {
                return true;
            }
        }
        return false;
    }

    private static List<HypothesisResponse.ValidatedHypothesis> dedupe(List<HypothesisResponse.ValidatedHypothesis> in) {
        Set<String> seen = new HashSet<>();
        List<HypothesisResponse.ValidatedHypothesis> out = new ArrayList<>();
        for (HypothesisResponse.ValidatedHypothesis h : in) {
            String k = HypothesisGrounding.normalizeForDedup(h.statement());
            if (k.isEmpty() || seen.contains(k)) {
                continue;
            }
            seen.add(k);
            out.add(h);
        }
        return out;
    }
}

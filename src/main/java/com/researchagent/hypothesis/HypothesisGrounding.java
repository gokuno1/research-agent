package com.researchagent.hypothesis;

import com.researchagent.api.dto.HypothesisResponse;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates that hypotheses are grounded in cross-paper claims and are not generic performance slogans.
 */
public final class HypothesisGrounding {

    private static final Pattern GENERIC_PERFORMANCE =
            Pattern.compile("\\b(improves?|enhances?|increases?|boosts?|optimizes?)\\s+.{0,24}\\bperformance\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MECHANISM_HINT = Pattern.compile(
            "\\b(because|due to|via|leading to|drives|reduces?|increases?|decreases?|amplif|caches?|"
                    + "eviction|miss(?:es)?|hits?|working set|memory bandwidth|contention|queue(?:ing)?|"
                    + "tail latency|latency distribution|skew|bottleneck|capacity)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SCOPE_HINT = Pattern.compile(
            "\\b(under|when|if|for|at scale|workload|constraint|given|assuming|beyond|below|above|"
                    + "with\\s+\\d+|p\\d+|percentile|memory|cpu bound|read-heavy|write-heavy|dataset)\\b",
            Pattern.CASE_INSENSITIVE);

    private HypothesisGrounding() {
    }

    public static boolean hasCrossPaperClaimSupport(List<String> supportingEvidence, Collection<String> knownPaperIds) {
        if (supportingEvidence == null || supportingEvidence.size() < 2) {
            return false;
        }
        Set<String> papers = resolveReferencedPaperIds(supportingEvidence, knownPaperIds);
        return papers.size() >= 2;
    }

    /**
     * Maps each evidence string to a known paper id when the string contains or starts with that id.
     */
    public static Set<String> resolveReferencedPaperIds(List<String> supportingEvidence, Collection<String> knownPaperIds) {
        Set<String> found = new HashSet<>();
        if (supportingEvidence == null || knownPaperIds == null) {
            return found;
        }
        List<String> sortedIds = knownPaperIds.stream().sorted((a, b) -> Integer.compare(b.length(), a.length())).toList();
        for (String ev : supportingEvidence) {
            if (ev == null || ev.isBlank()) {
                continue;
            }
            String norm = ev.trim();
            int hash = norm.indexOf('#');
            String head = hash > 0 ? norm.substring(0, hash) : norm;
            for (String pid : sortedIds) {
                if (head.equals(pid) || norm.contains(pid)) {
                    found.add(pid);
                    break;
                }
            }
        }
        return found;
    }

    public static boolean hasMechanismLanguage(HypothesisResponse.ValidatedHypothesis h) {
        String blob = h.statement() + " " + h.scope();
        if (MECHANISM_HINT.matcher(blob).find()) {
            return true;
        }
        return h.statement().length() >= 85;
    }

    public static boolean isConditionallyScoped(HypothesisResponse.ValidatedHypothesis h) {
        String scope = h.scope() == null ? "" : h.scope();
        if (scope.length() >= 45 && SCOPE_HINT.matcher(scope).find()) {
            return true;
        }
        String stmt = h.statement() == null ? "" : h.statement();
        return stmt.length() >= 55 && SCOPE_HINT.matcher(stmt).find();
    }

    public static boolean looksGenericPerformance(HypothesisResponse.ValidatedHypothesis h) {
        String s = h.statement() == null ? "" : h.statement();
        if (!GENERIC_PERFORMANCE.matcher(s).find()) {
            return false;
        }
        return !MECHANISM_HINT.matcher(s + " " + h.scope()).find();
    }

    public static String normalizeForDedup(String statement) {
        if (statement == null) {
            return "";
        }
        return statement.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}

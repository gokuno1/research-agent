package com.researchagent.domain;

import com.researchagent.retrieval.model.PaperRecord;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PaperDomainFilter {

    private static final Logger log = LoggerFactory.getLogger(PaperDomainFilter.class);
    private static final int EMBED_TEXT_CAP = 8_000;

    private final ObjectProvider<EmbeddingModel> embeddingModel;
    private final double similarityThreshold;
    private final int minKeywordHits;
    private final double minJaccard;

    public PaperDomainFilter(
            ObjectProvider<EmbeddingModel> embeddingModel,
            @Value("${agent.domain-similarity-threshold:0.38}") double similarityThreshold,
            @Value("${agent.domain-min-keyword-hits:1}") int minKeywordHits,
            @Value("${agent.domain-min-jaccard:0.06}") double minJaccard) {
        this.embeddingModel = embeddingModel;
        this.similarityThreshold = similarityThreshold;
        this.minKeywordHits = Math.max(1, minKeywordHits);
        this.minJaccard = minJaccard;
    }

    /**
     * Keeps papers whose title+abstract align with the domain (keyword overlap + optional embedding similarity).
     */
    public List<PaperRecord> filter(String question, DomainProfile domain, List<PaperRecord> papers) {
        if (papers == null || papers.isEmpty()) {
            return List.of();
        }
        EmbeddingModel embedder = embeddingModel.getIfAvailable();
        float[] questionVec = null;
        if (embedder != null && question != null && !question.isBlank()) {
            try {
                questionVec = embedder.embed(truncate(question, EMBED_TEXT_CAP));
            } catch (Exception e) {
                log.warn("Domain filter: question embedding failed, using keywords only — {}", e.toString());
            }
        }

        Set<String> qTokens = tokenBag(question == null ? "" : question.toLowerCase(Locale.ROOT));
        List<PaperRecord> kept = new ArrayList<>();
        for (PaperRecord p : papers) {
            String blob = ((p.title() == null ? "" : p.title()) + " "
                    + (p.abstractText() == null ? "" : p.abstractText())).toLowerCase(Locale.ROOT);

            int hits = countDomainHits(domain, blob);
            int requiredHits = domain.isEmpty() ? 0 : minKeywordHits;
            if (!domain.isEmpty() && hits < requiredHits) {
                log.debug("Domain filter: reject paperId={} (keywordHits={} required={})", p.paperId(), hits, requiredHits);
                continue;
            }

            Set<String> pTokens = tokenBag(blob);
            double jacc = jaccard(qTokens, pTokens);
            if (!qTokens.isEmpty() && !pTokens.isEmpty() && jacc < minJaccard && hits < Math.max(requiredHits, 2)) {
                log.debug(
                        "Domain filter: reject paperId={} (jacc={} minJaccard={} keywordHits={})",
                        p.paperId(),
                        jacc,
                        minJaccard,
                        hits);
                continue;
            }

            if (questionVec != null && embedder != null) {
                try {
                    String forEmbed = truncate(
                            (p.title() == null ? "" : p.title()) + "\n" + (p.abstractText() == null
                                    ? ""
                                    : p.abstractText()),
                            EMBED_TEXT_CAP);
                    float[] paperVec = embedder.embed(forEmbed);
                    double sim = CosineSimilarity.cosine(questionVec, paperVec);
                    if (sim < similarityThreshold) {
                        log.debug(
                                "Domain filter: reject paperId={} (cosine={} threshold={})",
                                p.paperId(),
                                sim,
                                similarityThreshold);
                        continue;
                    }
                } catch (Exception e) {
                    log.warn(
                            "Domain filter: paper embedding failed for paperId={}, using keywords/jaccard only — {}",
                            p.paperId(),
                            e.toString());
                    if (hits < Math.max(2, requiredHits)) {
                        continue;
                    }
                }
            }

            kept.add(p);
        }

        log.info("Domain filter: kept {} of {} papers (embeddingUsed={})", kept.size(), papers.size(), questionVec != null);
        return kept;
    }

    private static int countDomainHits(DomainProfile domain, String blob) {
        if (domain.isEmpty()) {
            return 1;
        }
        int c = 0;
        for (String term : domain.domainTerms()) {
            if (containsWholeWord(blob, term)) {
                c++;
            }
        }
        return c;
    }

    private static boolean containsWholeWord(String haystack, String term) {
        int i = 0;
        while (true) {
            int idx = haystack.indexOf(term, i);
            if (idx < 0) {
                return false;
            }
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(haystack.charAt(idx - 1));
            int end = idx + term.length();
            boolean rightOk = end >= haystack.length() || !Character.isLetterOrDigit(haystack.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            i = idx + 1;
        }
    }

    private static Set<String> tokenBag(String text) {
        Set<String> set = new HashSet<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                cur.append(c);
            } else {
                if (cur.length() >= 3) {
                    set.add(cur.toString());
                }
                cur.setLength(0);
            }
        }
        if (cur.length() >= 3) {
            set.add(cur.toString());
        }
        return set;
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        int inter = 0;
        for (String x : a) {
            if (b.contains(x)) {
                inter++;
            }
        }
        int union = a.size() + b.size() - inter;
        return union == 0 ? 0.0 : (double) inter / union;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}

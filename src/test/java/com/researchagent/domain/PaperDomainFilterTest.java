package com.researchagent.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.researchagent.retrieval.model.PaperRecord;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.ai.embedding.EmbeddingModel;

class PaperDomainFilterTest {

    @Test
    void retainsServingCachePaperAndDropsOffTopicWirelessPaper() {
        String q = "How does cache size affect tail latency in serving systems?";
        DomainProfile domain = HeuristicDomainExtractor.fromQuestion(q);

        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> embedder = mock(ObjectProvider.class);
        when(embedder.getIfAvailable()).thenReturn(null);

        PaperDomainFilter filter = new PaperDomainFilter(embedder, 0.38, 2, 0.06);
        List<PaperRecord> papers = List.of(
                new PaperRecord(
                        "openalex/wireless",
                        "5G MEC scheduling for ultra-reliable low latency",
                        "We study multi-access edge computing and radio access network slicing for factory automation.",
                        List.of(),
                        ""),
                new PaperRecord(
                        "arxiv/cache-tail",
                        "Tail latency in key-value caches under skewed popularity",
                        "Larger on-node caches reduce tail latency when the working set exceeds DRAM budget and eviction is LRU-like.",
                        List.of(),
                        ""));

        List<PaperRecord> kept = filter.filter(q, domain, papers);
        assertEquals(1, kept.size());
        assertEquals("arxiv/cache-tail", kept.get(0).paperId());
    }

    @Test
    void keywordOnlyAllowsStrongKeywordOverlapWhenNoEmbedder() {
        String q = "cache size vs tail latency";
        DomainProfile domain = HeuristicDomainExtractor.fromQuestion(q);
        ObjectProvider<EmbeddingModel> embedder = mock(ObjectProvider.class);
        when(embedder.getIfAvailable()).thenReturn(null);
        PaperDomainFilter filter = new PaperDomainFilter(embedder, 0.38, 2, 0.06);
        List<PaperRecord> kept = filter.filter(
                q,
                domain,
                List.of(new PaperRecord(
                        "p-cache",
                        "Caching effects",
                        "Increasing cache capacity raises hit rates and shortens high-percentile latency for read-heavy traces.",
                        List.of(),
                        "")));
        assertTrue(kept.size() >= 1);
    }
}

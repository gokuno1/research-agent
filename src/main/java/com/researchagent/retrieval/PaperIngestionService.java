package com.researchagent.retrieval;

import com.researchagent.domain.DomainProfile;
import com.researchagent.domain.PaperDomainFilter;
import com.researchagent.retrieval.model.PaperRecord;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

@Service
public class PaperIngestionService {

    private static final Logger log = LoggerFactory.getLogger(PaperIngestionService.class);

    private final OpenAlexClient openAlexClient;
    private final ArxivClient arxivClient;
    private final VectorStore vectorStore;
    private final PaperDomainFilter paperDomainFilter;

    public PaperIngestionService(
            OpenAlexClient openAlexClient,
            ArxivClient arxivClient,
            VectorStore vectorStore,
            PaperDomainFilter paperDomainFilter) {
        this.openAlexClient = openAlexClient;
        this.arxivClient = arxivClient;
        this.vectorStore = vectorStore;
        this.paperDomainFilter = paperDomainFilter;
    }

    /**
     * @param domain precomputed profile (e.g. LLM-derived once per run) so domain extraction is not repeated each iteration
     */
    public List<PaperRecord> retrieveAndIngest(String question, DomainProfile domain) {
        log.debug("Retrieval: query (chars={})", question == null ? 0 : question.length());
        List<PaperRecord> papers = new ArrayList<>();
        int beforeOpenAlex = papers.size();
        papers.addAll(openAlexClient.search(question, domain));
        int openAlexCount = papers.size() - beforeOpenAlex;
        int beforeArxiv = papers.size();
        papers.addAll(arxivClient.search(question));
        int arxivCount = papers.size() - beforeArxiv;
        log.info("Retrieval: openAlexPapers={} arxivPapers={} total={}", openAlexCount, arxivCount, papers.size());

        papers = paperDomainFilter.filter(question, domain, papers);

        List<Document> docs = new ArrayList<>();
        for (PaperRecord paper : papers) {
            String content = String.join("\n", paper.title(), paper.abstractText(), paper.fullText());
            docs.add(new Document(content));
        }
        if (!docs.isEmpty()) {
            log.debug("VectorStore.add: documents={}", docs.size());
            vectorStore.add(docs);
        } else {
            log.warn("Retrieval: no documents to add to vector store (empty result set)");
        }
        return papers;
    }
}

package com.researchagent.config;

import com.researchagent.retrieval.NoOpVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FallbackVectorStoreConfig {

    /**
     * Used when no {@link org.springframework.ai.embedding.EmbeddingModel} is available (e.g. Ollama not running).
     * {@link com.researchagent.retrieval.PaperIngestionService} only calls {@link VectorStore#add}; similarity search is unused.
     */
    @Bean
    @ConditionalOnMissingBean(VectorStore.class)
    public VectorStore fallbackVectorStore() {
        return new NoOpVectorStore();
    }
}

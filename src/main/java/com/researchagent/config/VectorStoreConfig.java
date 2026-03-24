package com.researchagent.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class VectorStoreConfig {

    /**
     * In-memory vector index backed by Ollama embeddings. Contents are snapshotted to disk
     * (see {@link SimpleVectorStorePersistence}) so vectors survive application restarts.
     */
    @Bean
    @ConditionalOnMissingBean(SimpleVectorStore.class)
    @ConditionalOnBean(EmbeddingModel.class)
    public SimpleVectorStore simpleVectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }
}

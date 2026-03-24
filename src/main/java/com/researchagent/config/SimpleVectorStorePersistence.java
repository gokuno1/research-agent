package com.researchagent.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBean(SimpleVectorStore.class)
public class SimpleVectorStorePersistence implements InitializingBean, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(SimpleVectorStorePersistence.class);

    private final SimpleVectorStore vectorStore;
    private final Path persistenceFile;

    public SimpleVectorStorePersistence(
            SimpleVectorStore vectorStore,
            @Value("${app.vector-store.persistence-file}") Path persistenceFile) {
        this.vectorStore = vectorStore;
        this.persistenceFile = persistenceFile.toAbsolutePath().normalize();
    }

    @Override
    public void afterPropertiesSet() throws IOException {
        Path parent = persistenceFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (Files.exists(persistenceFile)) {
            try {
                vectorStore.load(persistenceFile.toFile());
                log.info("Loaded vector store from {}", persistenceFile);
            } catch (Exception e) {
                log.warn("Could not load vector store from {} (starting empty): {}", persistenceFile, e.getMessage());
            }
        }
    }

    @Override
    public void destroy() throws IOException {
        Path parent = persistenceFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            vectorStore.save(persistenceFile.toFile());
            log.info("Saved vector store to {}", persistenceFile);
        } catch (Exception e) {
            log.warn("Could not save vector store to {}: {}", persistenceFile, e.getMessage());
        }
    }
}

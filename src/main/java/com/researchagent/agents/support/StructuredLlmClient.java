package com.researchagent.agents.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

@Component
public class StructuredLlmClient {

    private static final Logger log = LoggerFactory.getLogger(StructuredLlmClient.class);

    private static final String JSON_ONLY_REMINDER = """
            Output requirements: respond with a single JSON value only (object or array as instructed).
            No markdown code fences, no commentary before or after the JSON.
            """;

    private final ChatClient chatClient;

    public StructuredLlmClient(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    /**
     * First attempt uses {@code userMessage}; on empty output, retries once with a stricter JSON-only reminder.
     */
    public String completeJson(String systemPrompt, String userMessage) {
        log.debug(
                "LLM call: systemPromptChars={} userMessageChars={}",
                systemPrompt == null ? 0 : systemPrompt.length(),
                userMessage == null ? 0 : userMessage.length());
        String first = call(systemPrompt, userMessage);
        if (first != null && !first.isBlank()) {
            log.debug("LLM response: chars={} (first attempt)", first.length());
            return first;
        }
        log.warn("LLM returned empty content; retrying with JSON-only reminder appended to user message");
        String second = call(systemPrompt, userMessage + "\n\n" + JSON_ONLY_REMINDER);
        if (second != null && !second.isBlank()) {
            log.debug("LLM response: chars={} (second attempt)", second.length());
            return second;
        }
        log.error("LLM returned empty content after retry; failing structured JSON call");
        throw new IllegalStateException("Model returned an empty response for structured JSON output");
    }

    private String call(String systemPrompt, String userMessage) {
        long t0 = System.nanoTime();
        String content = chatClient.prompt()
                .system(systemPrompt)
                .user(userMessage)
                .call()
                .content();
        log.debug("LLM round-trip: {} ms", (System.nanoTime() - t0) / 1_000_000L);
        return content;
    }
}

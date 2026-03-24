package com.researchagent.api.validation;

import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class InputGuard {

    private static final Set<String> GOAL_WORDS = Set.of("build", "create", "implement", "design", "develop", "make");

    public void validateQuestionSpace(String input) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("Input must be a non-empty research question or investigation space");
        }

        String normalized = input.toLowerCase(Locale.ROOT);
        boolean containsGoalWord = GOAL_WORDS.stream().anyMatch(normalized::contains);
        boolean looksLikeQuestionSpace = normalized.contains("what") || normalized.contains("under what")
                || normalized.contains("which") || normalized.contains("why") || normalized.contains("how does")
                || normalized.contains("limits") || normalized.contains("conditions");

        if (containsGoalWord && !looksLikeQuestionSpace) {
            throw new IllegalArgumentException("Invalid input. Provide a research question, not a build goal.");
        }
    }
}

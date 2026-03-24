package com.researchagent.api.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class InputGuardTest {

    private final InputGuard guard = new InputGuard();

    @Test
    void acceptsQuestionSpace() {
        assertDoesNotThrow(() -> guard.validateQuestionSpace("What limits throughput vs energy efficiency in processor architectures?"));
    }

    @Test
    void rejectsGoalInput() {
        assertThrows(IllegalArgumentException.class, () -> guard.validateQuestionSpace("Build a faster processor"));
    }
}

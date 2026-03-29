package com.researchagent.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import com.researchagent.retrieval.model.SelectedField;
import org.junit.jupiter.api.Test;

class QuestionFieldSelectorTest {

    @Test
    void selectsAllowedFieldFromCatalog() {
        StructuredLlmClient llm = mock(StructuredLlmClient.class);
        when(llm.completeJson(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("""
                        {"field_id":17,"field_name":"Computer Science","domain":"Physical Sciences"}
                        """);

        QuestionFieldSelector selector = new QuestionFieldSelector(llm, new LlmJsonParser(new ObjectMapper()), new ObjectMapper());
        SelectedField selected = selector.select("How can retrieval augmented generation reduce hallucinations?");

        assertEquals(17, selected.fieldId());
        assertEquals("Computer Science", selected.fieldName());
    }

    @Test
    void rejectsFieldOutsideCatalog() {
        StructuredLlmClient llm = mock(StructuredLlmClient.class);
        when(llm.completeJson(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("""
                        {"field_id":999,"field_name":"Unknown","domain":"Unknown"}
                        """);

        QuestionFieldSelector selector = new QuestionFieldSelector(llm, new LlmJsonParser(new ObjectMapper()), new ObjectMapper());
        assertThrows(IllegalStateException.class, () -> selector.select("Any question"));
    }
}


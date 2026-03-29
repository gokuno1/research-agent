package com.researchagent.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchagent.agents.support.LlmJsonParser;
import com.researchagent.agents.support.StructuredLlmClient;
import com.researchagent.retrieval.model.SelectedField;
import com.researchagent.retrieval.model.SelectedSubfields;
import com.researchagent.retrieval.model.SubfieldRecord;
import java.util.List;
import org.junit.jupiter.api.Test;

class SubfieldSelectorTest {

    @Test
    void enforcesTopTwoAndWhitelistsCandidateIds() {
        StructuredLlmClient llm = mock(StructuredLlmClient.class);
        when(llm.completeJson(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("""
                        {"selected_subfield_ids":["https://openalex.org/subfields/1702","invalid-id","https://openalex.org/subfields/1708"]}
                        """);
        SubfieldSelector selector = new SubfieldSelector(llm, new LlmJsonParser(new ObjectMapper()), new ObjectMapper(), 2);

        List<SubfieldRecord> candidates = List.of(
                new SubfieldRecord("https://openalex.org/subfields/1702", "Artificial Intelligence", "", ""),
                new SubfieldRecord("https://openalex.org/subfields/1708", "Software", "", ""),
                new SubfieldRecord("https://openalex.org/subfields/1706", "Computer Vision", "", ""));

        SelectedSubfields selected = selector.select(
                "How can LLM agents improve software engineering workflows?",
                new SelectedField(17, "Computer Science", "Physical Sciences"),
                candidates);

        assertEquals(List.of("https://openalex.org/subfields/1702", "https://openalex.org/subfields/1708"), selected.subfieldIds());
    }
}


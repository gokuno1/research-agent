package com.researchagent.api;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.researchagent.api.dto.HypothesisResponse;
import com.researchagent.api.validation.InputGuard;
import com.researchagent.orchestration.LoopController;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = {HypothesisController.class, ApiExceptionHandler.class},
        excludeAutoConfiguration = JacksonAutoConfiguration.class)
class HypothesisControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private InputGuard inputGuard;

    @MockBean
    private LoopController loopController;

    @Test
    void returnsJsonSchemaTopLevelKeys() throws Exception {
        HypothesisResponse response = new HypothesisResponse(
                List.of(new HypothesisResponse.ValidatedHypothesis(
                        "s", "sc under test workload assumptions", 0.5, List.of("e1", "e2"), List.of(), List.of("p1"), List.of("f1"))),
                List.of(),
                List.of());
        when(loopController.run(anyString(), anyInt())).thenReturn(response);

        mvc.perform(post("/api/hypotheses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{" +
                                "\"question\":\"What limits throughput?\"," +
                                "\"maxIterations\":1" +
                                "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validated_hypotheses").exists())
                .andExpect(jsonPath("$.contradiction_clusters").exists())
                .andExpect(jsonPath("$.derived_research_topics").exists());
    }
}

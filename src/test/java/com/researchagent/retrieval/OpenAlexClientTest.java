package com.researchagent.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OpenAlexClientTest {

    @Test
    void buildsSubfieldsFilterUsingFieldId() {
        assertEquals("field.id:17", OpenAlexClient.buildSubfieldsFilter(17));
    }
}


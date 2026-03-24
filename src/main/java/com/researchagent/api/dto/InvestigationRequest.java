package com.researchagent.api.dto;

import jakarta.validation.constraints.NotBlank;

public record InvestigationRequest(@NotBlank String question, Integer maxIterations) {
}

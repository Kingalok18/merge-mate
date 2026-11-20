package com.mergemate.dto;

import com.mergemate.entity.RiskLevel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/**
 * The AI's review as a Java record. Spring AI's .entity(AiReviewResult.class)
 * turns Gemini's JSON reply straight into this object.
 */
public record AiReviewResult(
        @NotEmpty @Size(max = 6) List<@NotBlank String> summary,
        @NotNull List<@Valid AiIssue> issues,
        @NotNull RiskLevel aiRisk,
        @NotNull @Min(1) @Max(10) Integer score) {}

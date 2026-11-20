package com.mergemate.dto;

import com.mergemate.entity.BuildErrorType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** The AI's explanation of a failed build (JSON -> record via Spring AI). */
public record BuildErrorExplanation(
        @NotNull BuildErrorType errorType,
        @NotBlank String whatFailed,
        @NotBlank String why,
        @NotBlank String howToFix) {}

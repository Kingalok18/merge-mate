package com.mergemate.dto;

import jakarta.validation.constraints.NotBlank;

/** The AI's answer for Ask MergeMate, with citations like [1] inside the text. */
public record RagAnswer(@NotBlank String answer) {}

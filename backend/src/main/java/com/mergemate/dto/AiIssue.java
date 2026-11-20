package com.mergemate.dto;

import com.mergemate.entity.IssueType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * One issue in the AI's JSON reply. Field names = JSON keys.
 * "type" is an enum, so the JSON format Spring AI sends to Gemini lists the allowed values.
 */
public record AiIssue(
        @NotBlank String file,
        @Positive Integer line,
        @Positive Integer endLine,
        @NotNull IssueType type,
        @NotBlank String message,
        String suggestion,
        String suggestedCode,
        String relatedRef) {

    public AiIssue withoutLine() {
        return new AiIssue(file, null, null, type, message, suggestion, null, relatedRef);
    }

    public AiIssue withoutSuggestedCode() {
        return new AiIssue(file, line, endLine, type, message, suggestion, null, relatedRef);
    }
}

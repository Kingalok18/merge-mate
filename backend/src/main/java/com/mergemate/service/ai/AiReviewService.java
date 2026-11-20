package com.mergemate.service.ai;

import com.mergemate.dto.AiReviewResult;

import java.util.Optional;

/**
 * Our own interface around the AI, so the rest of the app doesn't care whether
 * Gemini (SpringAiReviewService) or canned answers (FakeAiService) are used.
 */
public interface AiReviewService {

    /** The review, or empty if the AI failed (rule-based results are still posted). */
    Optional<AiReviewResult> review(ReviewPrompt prompt);
}

package com.mergemate.service.ai;

import com.mergemate.dto.AiReviewResult;
import com.mergemate.dto.BuildErrorExplanation;

import java.util.Optional;

/**
 * Our own interface around the AI, so the rest of the app doesn't care whether
 * Gemini (SpringAiReviewService) or canned answers (FakeAiService) are used.
 * Every method returns empty if the AI failed; callers then fall back to rule-based results.
 */
public interface AiReviewService {

    Optional<AiReviewResult> review(ReviewPrompt prompt);

    /** @param log already cleaned and masked */
    Optional<BuildErrorExplanation> explainBuild(String workflow, String job, String log);
}

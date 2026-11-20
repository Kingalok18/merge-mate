package com.mergemate.service.ai;

import com.mergemate.dto.AiReviewResult;
import com.mergemate.dto.BuildErrorExplanation;

import java.util.List;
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

    /**
     * Ask MergeMate: answer from the numbered context only.
     * @param context    pieces labelled [1]..[k]
     * @param insistOnCitations true on the retry after an answer without valid citations
     */
    Optional<String> answerQuestion(String question, String context, List<ContextPiece> pieces, boolean insistOnCitations);

    /** What the fake AI needs to know about each numbered piece (the real AI just reads the text). */
    record ContextPiece(int number, String label) {}
}

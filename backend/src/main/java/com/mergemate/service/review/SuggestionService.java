package com.mergemate.service.review;

import com.mergemate.config.ReviewProperties;
import com.mergemate.entity.IssueSource;
import com.mergemate.entity.Review;
import com.mergemate.entity.ReviewIssue;
import com.mergemate.service.github.GitHubClient;
import com.mergemate.service.github.GitHubClient.InlineComment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Posts fixes as GitHub "suggested changes" on the exact lines (max 5 per review).
 * The developer clicks "Commit suggestion" to apply one - MergeMate itself never commits.
 * Only findings that passed the grounding guard with a valid line + suggested code are posted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SuggestionService {

    private final GitHubClient gitHub;
    private final ReviewProperties props;

    /** Returns how many inline suggestions were posted. */
    public int post(String token, String fullName, int prNumber, String commitSha, Review review) {
        List<ReviewIssue> candidates = review.getIssues().stream()
                .filter(i -> i.getSource() == IssueSource.AI && i.getLineNumber() != null && i.getSuggestedCode() != null)
                .limit(props.maxInlineSuggestions())
                .toList();
        if (candidates.isEmpty()) return 0;

        List<InlineComment> comments = candidates.stream().map(i -> new InlineComment(i.getFileName(),
                i.getEndLine() != null && i.getEndLine() > i.getLineNumber() ? i.getLineNumber() : null,
                i.getEndLine() != null ? i.getEndLine() : i.getLineNumber(),
                body(i))).toList();
        try {
            gitHub.createReview(token, fullName, prNumber, commitSha, comments);
            candidates.forEach(i -> i.setPostedInline(true));
            return candidates.size();
        } catch (Exception e) {
            // e.g. GitHub refuses a line that moved; the findings are still in the summary comment
            log.warn("Posting inline suggestions on {}#{} failed: {}", fullName, prNumber, e.getMessage());
            return 0;
        }
    }

    static String body(ReviewIssue i) {
        return "**MergeMate (" + i.getIssueType() + "):** " + i.getMessage()
                + (i.getSuggestionText() != null ? "\n\n" + i.getSuggestionText() : "")
                + "\n\n```suggestion\n" + i.getSuggestedCode().stripTrailing() + "\n```";
    }
}

package com.mergemate.dto;

import com.mergemate.entity.BuildError;
import com.mergemate.entity.Review;
import com.mergemate.entity.ReviewIssue;
import com.mergemate.entity.SecurityAlert;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Response shapes for the dashboard pages (all records, built from entities inside a transaction). */
public final class ReviewDtos {

    private ReviewDtos() {}

    public record ReviewSummary(Long id, Long repoId, String repoName, int prNumber, String prTitle, String author,
                                String riskLevel, Integer score, int breakingChanges, int securityAlerts,
                                int findingsBlocked, int suggestionsPosted, int contextChunksUsed,
                                String status, LocalDateTime createdAt) {

        public static ReviewSummary from(Review r) {
            return new ReviewSummary(r.getId(), r.getRepo().getId(), r.getRepo().getFullName(), r.getPrNumber(),
                    r.getPrTitle(), r.getAuthor(), r.getRiskLevel() == null ? null : r.getRiskLevel().name(),
                    r.getScore(), r.getBreakingChanges(), r.getAlerts().size(), r.getFindingsBlocked(),
                    r.getSuggestionsPosted(), r.getContextChunksUsed(), r.getStatus().name(), r.getCreatedAt());
        }
    }

    public record Issue(Long id, String fileName, Integer lineNumber, Integer endLine, String type, String source,
                        String message, String suggestion, String suggestedCode, boolean postedInline,
                        String relatedFile, Integer relatedLine) {

        public static Issue from(ReviewIssue i) {
            return new Issue(i.getId(), i.getFileName(), i.getLineNumber(), i.getEndLine(), i.getIssueType().name(),
                    i.getSource().name(), i.getMessage(), i.getSuggestionText(), i.getSuggestedCode(),
                    i.isPostedInline(), i.getRelatedFile(), i.getRelatedLine());
        }
    }

    public record Alert(String fileName, Integer lineNumber, String type) {
        public static Alert from(SecurityAlert a) {
            return new Alert(a.getFileName(), a.getLineNumber(), a.getAlertType().name());
        }
    }

    public record ReviewDetail(ReviewSummary review, String commitSha, List<String> summary, int linesAdded,
                               int linesRemoved, int filesChanged, int changedMethods, boolean aiAvailable,
                               String errorMessage, List<String> contextSources, String commentUrl, String prUrl,
                               List<Issue> issues, List<Alert> alerts) {

        public static ReviewDetail from(Review r) {
            return new ReviewDetail(ReviewSummary.from(r), r.getCommitSha(),
                    r.getSummary() == null ? List.of() : Arrays.asList(r.getSummary().split("\n")),
                    r.getLinesAdded(), r.getLinesRemoved(), r.getFilesChanged(), r.getChangedMethods(),
                    r.isAiAvailable(), r.getErrorMessage(),
                    r.getContextSources() == null ? List.of() : Arrays.asList(r.getContextSources().split("\n")),
                    r.getCommentUrl(), "https://github.com/" + r.getRepo().getFullName() + "/pull/" + r.getPrNumber(),
                    r.getIssues().stream().map(Issue::from).toList(),
                    r.getAlerts().stream().map(Alert::from).toList());
        }
    }

    public record BuildErrorItem(Long id, Long repoId, String repoName, Integer prNumber, Long runId,
                                 String workflowName, String jobName, String errorType, String explanation,
                                 String fix, String runUrl, String commentUrl, LocalDateTime createdAt) {

        public static BuildErrorItem from(BuildError e) {
            return new BuildErrorItem(e.getId(), e.getRepo().getId(), e.getRepo().getFullName(), e.getPrNumber(),
                    e.getRunId(), e.getWorkflowName(), e.getJobName(),
                    e.getErrorType() == null ? null : e.getErrorType().name(), e.getExplanation(), e.getFix(),
                    e.getRunUrl(), e.getCommentUrl(), e.getCreatedAt());
        }
    }

    public record WeekCount(String week, long count) {}

    public record DashboardStats(long prsReviewed, long breakingChanges, long securityAlerts, long findingsBlocked,
                                 long suggestionsPosted, long buildErrors, Map<String, Long> riskCounts,
                                 List<WeekCount> reviewsPerWeek, List<ReviewSummary> recent) {}
}

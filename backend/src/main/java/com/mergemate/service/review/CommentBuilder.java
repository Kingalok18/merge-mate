package com.mergemate.service.review;

import com.mergemate.entity.*;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Builds the single summary comment MergeMate posts on a pull request (GitHub Markdown).
 * The hidden marker lets us find our own comment again and update it on the next push.
 */
@Component
public class CommentBuilder {

    public static final String MARKER = "<!-- mergemate -->";

    public String build(Review review, List<String> riskReasons, List<String> notes) {
        StringBuilder md = new StringBuilder();
        md.append(MARKER).append('\n');
        md.append("## 🤖 MergeMate Review\n");
        md.append("**Risk:** ").append(riskBadge(review.getRiskLevel()))
          .append("  |  **Score:** ").append(review.getScore() == null ? "–" : review.getScore() + "/10")
          .append("  |  🔎 Context: ").append(contextText(review.getContextChunksUsed())).append('\n');
        if (!riskReasons.isEmpty()) {
            md.append("<sub>Why: ").append(String.join("; ", riskReasons)).append("</sub>\n");
        }

        if (review.getSummary() != null && !review.getSummary().isBlank()) {
            md.append("\n### Summary\n");
            for (String point : review.getSummary().split("\n")) {
                md.append("- ").append(point).append('\n');
            }
        }

        List<ReviewIssue> breaking = review.getIssues().stream()
                .filter(i -> i.getIssueType() == IssueType.BREAKING_CHANGE).toList();
        if (!breaking.isEmpty()) {
            md.append("\n### 💥 Possible Breaking Changes\n");
            for (ReviewIssue i : breaking) {
                md.append("- ").append(i.getMessage());
                if (i.getRelatedFile() != null) {
                    md.append(" (`").append(fileName(i.getRelatedFile()))
                      .append(i.getRelatedLine() != null ? ":" + i.getRelatedLine() : "").append("`)");
                }
                md.append('\n');
            }
        }

        if (!review.getAlerts().isEmpty()) {
            md.append("\n### ⚠️ Security Alerts\n");
            for (SecurityAlert a : review.getAlerts()) {
                md.append("- ").append(alertText(a.getAlertType())).append(" in `").append(a.getFileName()).append('`')
                  .append(a.getLineNumber() != null ? " (line " + a.getLineNumber() + ")" : "").append('\n');
            }
            md.append("<sub>Secrets were masked before anything was sent to the AI. "
                    + "Remove them from the code and rotate (replace) them.</sub>\n");
        }

        List<ReviewIssue> others = review.getIssues().stream()
                .filter(i -> i.getIssueType() != IssueType.BREAKING_CHANGE).toList();
        if (!others.isEmpty()) {
            md.append("\n### Other Suggestions\n");
            int n = 1;
            for (ReviewIssue i : others) {
                md.append(n++).append(". **").append(fileName(i.getFileName()))
                  .append(i.getLineNumber() != null ? ":" + i.getLineNumber() : "").append("** (")
                  .append(i.getIssueType()).append("): ").append(i.getMessage());
                if (i.getSuggestionText() != null && !i.getSuggestionText().isBlank()) {
                    md.append(" → ").append(i.getSuggestionText());
                }
                md.append('\n');
            }
        }

        if (review.getIssues().isEmpty() && review.getAlerts().isEmpty() && review.isAiAvailable()) {
            md.append("\n✅ No problems found.\n");
        }

        md.append('\n');
        if (review.getSuggestionsPosted() > 0) {
            md.append("💡 ").append(review.getSuggestionsPosted()).append(" one-click fix")
              .append(review.getSuggestionsPosted() == 1 ? " was" : "es were")
              .append(" added on the changed lines — click **Commit suggestion** to apply.\n");
        }
        if (review.getFindingsBlocked() > 0) {
            md.append("<sub>").append(review.getFindingsBlocked())
              .append(review.getFindingsBlocked() == 1 ? " AI comment was" : " AI comments were")
              .append(" removed by the grounding check.</sub>\n");
        }
        for (String note : notes) {
            md.append("<sub>ℹ️ ").append(note).append("</sub>\n");
        }
        md.append("<sub>Commit ").append(shortSha(review.getCommitSha()))
          .append(" · MergeMate only comments and suggests; it never approves, merges or pushes code.</sub>\n");
        return md.toString();
    }

    private static String riskBadge(RiskLevel level) {
        if (level == null) return "–";
        return switch (level) {
            case HIGH -> "🔴 HIGH";
            case MEDIUM -> "🟠 MEDIUM";
            case LOW -> "🟢 LOW";
        };
    }

    private static String contextText(int chunks) {
        return chunks == 0 ? "diff only" : chunks + " related code piece" + (chunks == 1 ? "" : "s") + " used";
    }

    private static String alertText(AlertType type) {
        return switch (type) {
            case AWS_KEY -> "AWS access key found";
            case GITHUB_TOKEN -> "GitHub token found";
            case PRIVATE_KEY -> "Private key found";
            case PASSWORD -> "Hard-coded password found";
            case ENV_FILE -> "`.env` file added";
        };
    }

    static String fileName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String shortSha(String sha) {
        return sha == null ? "" : sha.substring(0, Math.min(7, sha.length()));
    }
}

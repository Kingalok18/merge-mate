package com.mergemate.service.guard;

import com.mergemate.dto.AiIssue;
import com.mergemate.entity.IssueType;
import com.mergemate.service.code.DiffParser.FileDiff;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Hallucination guard: every AI finding must point at something real.
 *
 * 1. The file must be one of the PR's changed files - or, for a BREAKING_CHANGE,
 *    relatedRef must name a real context chunk (C1, C2, ...). Otherwise: BLOCKED.
 * 2. A line must be an added/changed line of that file (new side). If not, the finding
 *    is kept but without a line (summary only, no inline suggestion).
 * 3. suggestedCode is kept only for a valid line range and only if it really changes something.
 * 4. Duplicates (same file + line + type) are removed.
 */
@Slf4j
@Component
public class GroundingGuard {

    public record ReviewCheck(List<AiIssue> kept, int blocked, int movedToSummary) {}

    public ReviewCheck checkReview(List<AiIssue> issues, Map<String, FileDiff> changedFiles, Set<String> contextRefs) {
        List<AiIssue> kept = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int blocked = 0;
        int moved = 0;

        for (AiIssue issue : issues) {
            FileDiff file = changedFiles.get(issue.file());
            boolean groundedBreakingChange = issue.type() == IssueType.BREAKING_CHANGE
                    && issue.relatedRef() != null && contextRefs.contains(issue.relatedRef());

            // Rule 1: the file must exist in the PR (or a real context chunk for breaking changes)
            if (file == null && !groundedBreakingChange) {
                log.info("Guard blocked finding for {} (not in this PR): {}", issue.file(), issue.message());
                blocked++;
                continue;
            }

            // Rule 2: the line must be an added/changed line
            AiIssue checked = issue;
            if (issue.line() != null && (file == null || !validRange(file, issue.line(), endOf(issue)))) {
                log.info("Guard removed line {} of {} (not a changed line)", issue.line(), issue.file());
                checked = issue.withoutLine();
                moved++;
            }

            // Rule 3: suggested code only for a valid range and a real change
            if (checked.suggestedCode() != null && !usefulSuggestion(file, checked)) {
                checked = checked.withoutSuggestedCode();
            }

            // Rule 4: no duplicates
            if (seen.add(checked.file() + ":" + checked.line() + ":" + checked.type())) {
                kept.add(checked);
            }
        }
        return new ReviewCheck(kept, blocked, moved);
    }

    private static int endOf(AiIssue i) {
        return i.endLine() == null || i.endLine() < i.line() ? i.line() : i.endLine();
    }

    /** Every line from start to end must be an added line. */
    private static boolean validRange(FileDiff file, int start, int end) {
        for (int line = start; line <= end; line++) {
            if (!file.isAddedLine(line)) return false;
        }
        return true;
    }

    private static boolean usefulSuggestion(FileDiff file, AiIssue issue) {
        if (file == null || issue.line() == null || issue.suggestedCode().isBlank()) return false;
        StringBuilder current = new StringBuilder();
        for (int line = issue.line(); line <= endOf(issue); line++) {
            current.append(file.addedLines().get(line)).append('\n');
        }
        return !normalize(current.toString()).equals(normalize(issue.suggestedCode()));
    }

    private static String normalize(String code) {
        return code.replaceAll("\\s+", " ").trim();
    }
}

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
 * 1. The file must be one of the PR's changed files - or, for a BREAKING_CHANGE, it must point
 *    at related code the AI was really given: relatedRef names a real context piece (C1, C2, ...)
 *    or the file is the file of one of those pieces. Otherwise: BLOCKED.
 *    (Such a breaking change keeps its line: it is the caller's line in the context, not a diff line.)
 * 2. A line must be an added/changed line of that file (new side). If not, the finding
 *    is kept but without a line (summary only, no inline suggestion).
 * 3. suggestedCode is kept only for a valid line range and only if it really changes something.
 * 4. Duplicates (same file + line + type) are removed.
 */
@Slf4j
@Component
public class GroundingGuard {

    public record ReviewCheck(List<AiIssue> kept, int blocked, int movedToSummary) {}

    /** Running totals for the evaluation report (experiment 3). */
    public record Totals(int blocked, int movedToSummary, List<String> blockedFindings) {}

    private final java.util.concurrent.atomic.AtomicInteger totalBlocked = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger totalMoved = new java.util.concurrent.atomic.AtomicInteger();
    private final List<String> blockedLog = java.util.Collections.synchronizedList(new ArrayList<>());

    public Totals totalsAndReset() {
        Totals t = new Totals(totalBlocked.getAndSet(0), totalMoved.getAndSet(0), List.copyOf(blockedLog));
        blockedLog.clear();
        return t;
    }

    public ReviewCheck checkReview(List<AiIssue> issues, Map<String, FileDiff> changedFiles, Set<String> contextRefs) {
        return checkReview(issues, changedFiles, contextRefs, Set.of());
    }

    /** @param contextFiles files of the related code pieces given to the AI */
    public ReviewCheck checkReview(List<AiIssue> issues, Map<String, FileDiff> changedFiles,
                                   Set<String> contextRefs, Set<String> contextFiles) {
        ReviewCheck result = check(issues, changedFiles, contextRefs, contextFiles);
        totalBlocked.addAndGet(result.blocked());
        totalMoved.addAndGet(result.movedToSummary());
        return result;
    }

    private ReviewCheck check(List<AiIssue> issues, Map<String, FileDiff> changedFiles,
                              Set<String> contextRefs, Set<String> contextFiles) {
        List<AiIssue> kept = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int blocked = 0;
        int moved = 0;

        for (AiIssue issue : issues) {
            FileDiff file = changedFiles.get(issue.file());
            boolean groundedBreakingChange = issue.type() == IssueType.BREAKING_CHANGE
                    && ((issue.relatedRef() != null && contextRefs.contains(issue.relatedRef()))
                        || contextFiles.contains(issue.file()));

            // Rule 1: the file must exist in the PR (or be real context for breaking changes)
            if (file == null && !groundedBreakingChange) {
                log.info("Guard blocked finding for {} (not in this PR): {}", issue.file(), issue.message());
                if (blockedLog.size() < 200) blockedLog.add(issue.file() + ":" + issue.line() + " (" + issue.type() + ") " + issue.message());
                blocked++;
                continue;
            }

            // A breaking change reported in a caller's file (from the context): keep its line, no code suggestion
            if (file == null) {
                AiIssue inContext = issue.withoutSuggestedCode();
                if (seen.add(inContext.file() + ":" + inContext.line() + ":" + inContext.type())) {
                    kept.add(inContext);
                }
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

    // ---------------------------------------------------------------- RAG answers

    /** [1] or a list like [1, 3] */
    private static final java.util.regex.Pattern CITATION = java.util.regex.Pattern.compile("\\[(\\d+(?:\\s*,\\s*\\d+)*)]");

    /** @param answer the text with invalid citations removed; validCitations = numbers that point at real sources */
    public record CitationCheck(String answer, Set<Integer> validCitations, int removed) {}

    /**
     * Every [n] in an answer must point at one of the k retrieved sources.
     * Invalid ones (e.g. [7] when only 5 sources were given) are removed and counted.
     */
    public CitationCheck checkCitations(String answer, int sourceCount) {
        Set<Integer> valid = new TreeSet<>();
        int[] removed = {0};
        String cleaned = CITATION.matcher(answer).replaceAll(m -> {
            StringBuilder kept = new StringBuilder();
            for (String part : m.group(1).split("\\s*,\\s*")) {
                int n = Integer.parseInt(part);
                if (n >= 1 && n <= sourceCount) {
                    valid.add(n);
                    kept.append('[').append(n).append(']');   // [1, 3] -> [1][3]
                } else {
                    removed[0]++;
                }
            }
            return kept.toString();
        });
        if (removed[0] > 0) {
            log.info("Guard removed {} invalid citation(s)", removed[0]);
            cleaned = cleaned.replaceAll(" +([.,;:])", "$1").replaceAll(" {2,}", " ").trim();
        }
        return new CitationCheck(cleaned, valid, removed[0]);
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

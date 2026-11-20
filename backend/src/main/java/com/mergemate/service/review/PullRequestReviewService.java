package com.mergemate.service.review;

import com.mergemate.config.ReviewProperties;
import com.mergemate.dto.AiIssue;
import com.mergemate.dto.AiReviewResult;
import com.mergemate.entity.*;
import com.mergemate.repository.GitRepoRepository;
import com.mergemate.repository.ReviewRepository;
import com.mergemate.service.AuthService;
import com.mergemate.service.ai.AiReviewService;
import com.mergemate.service.ai.ReviewPrompt;
import com.mergemate.service.code.DiffParser;
import com.mergemate.service.code.DiffParser.FileDiff;
import com.mergemate.service.github.GitHubClient;
import com.mergemate.service.guard.GroundingGuard;
import com.mergemate.service.rag.ChunkingService;
import com.mergemate.service.rag.IndexingService;
import com.mergemate.service.security.SecurityCheckService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * The main review flow for one pull request commit:
 *  1. get the changed files (diff)               6. inline one-click suggestions
 *  2. security check + mask secrets              7. risk level
 *  3. repository context + breaking changes      8. post / update the summary comment
 *  4. AI review (diff + context)                 9. save everything in MySQL
 *  5. hallucination guard
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PullRequestReviewService {

    private final GitRepoRepository repoRepository;
    private final ReviewRepository reviewRepository;
    private final AuthService authService;
    private final GitHubClient gitHub;
    private final SecurityCheckService securityCheck;
    private final AiReviewService aiReviewService;
    private final GroundingGuard groundingGuard;
    private final RiskService riskService;
    private final CommentBuilder commentBuilder;
    private final ReviewProperties props;
    private final IndexingService indexingService;
    private final ChunkingService chunking;
    private final ContextBuilderService contextBuilder;
    private final SuggestionService suggestionService;

    /** Called from the webhook; runs in a background thread so GitHub gets its reply at once. */
    @Async
    public void reviewAsync(Long repoId, PullRequestEvent pr) {
        try {
            review(repoId, pr);
        } catch (Exception e) {
            log.error("Review of PR #{} in repo {} failed", pr.number(), repoId, e);
        }
    }

    public Review review(Long repoId, PullRequestEvent pr) {
        GitRepo repo = repoRepository.findWithUserById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown repository " + repoId));

        // The same commit is never reviewed twice (GitHub can resend the same event)
        Optional<Review> existing = reviewRepository.findByRepoIdAndPrNumberAndCommitSha(repoId, pr.number(), pr.headSha());
        if (existing.isPresent()) {
            if (existing.get().getStatus() == ReviewStatus.DONE) {
                log.info("PR #{} commit {} already reviewed - skipping", pr.number(), pr.headSha());
                return existing.get();
            }
            reviewRepository.delete(existing.get());   // a failed review may be retried
        }

        Review review = new Review();
        review.setRepo(repo);
        review.setPrNumber(pr.number());
        review.setPrTitle(pr.title());
        review.setAuthor(pr.author());
        review.setCommitSha(pr.headSha());
        try {
            runReview(repo, pr, review);
            review.setStatus(ReviewStatus.DONE);
        } catch (Exception e) {
            log.error("Review of {}#{} failed", repo.getFullName(), pr.number(), e);
            review.setStatus(ReviewStatus.FAILED);
            review.setErrorMessage(truncate(String.valueOf(e.getMessage()), 500));
        }
        Review saved = reviewRepository.save(review);
        if (saved.getStatus() == ReviewStatus.DONE) {
            addToKnowledgeBase(repoId, saved);
        }
        return saved;
    }

    /** So "Which PRs had security problems?" can be answered right away. Never breaks the review. */
    private void addToKnowledgeBase(Long repoId, Review review) {
        try {
            indexingService.addChunk(repoId, chunking.reviewChunk(repoId, review));
        } catch (Exception e) {
            log.warn("Could not add review {} to the knowledge base: {}", review.getId(), e.getMessage());
        }
    }

    private void runReview(GitRepo repo, PullRequestEvent pr, Review review) {
        String token = authService.getGitHubToken(repo.getUser());
        List<String> notes = new ArrayList<>();

        // 1. Changed files
        Map<String, FileDiff> files = new LinkedHashMap<>();
        for (GitHubClient.PrFile f : gitHub.listPullRequestFiles(token, repo.getFullName(), pr.number())) {
            files.put(f.filename(), DiffParser.parse(f.filename(), f.status(), f.patch()));
        }
        review.setFilesChanged(files.size());
        review.setLinesAdded(files.values().stream().mapToInt(FileDiff::linesAdded).sum());
        review.setLinesRemoved(files.values().stream().mapToInt(FileDiff::linesRemoved).sum());

        // 2. Secrets (rule-based) + masked diff for the AI
        for (var finding : securityCheck.scan(List.copyOf(files.values()))) {
            SecurityAlert alert = new SecurityAlert();
            alert.setFileName(finding.file());
            alert.setLineNumber(finding.line());
            alert.setAlertType(finding.type());
            review.addAlert(alert);
        }
        String maskedDiff = buildMaskedDiff(files.values(), notes);

        // 3. Repository context: changed methods, breaking changes (rule), related code for the AI
        var context = contextBuilder.build(repo, pr.title(), files, new ContextBuilderService.FileSource() {
            public String head(String path) { return securityCheck.mask(gitHub.getFileContent(token, repo.getFullName(), path, pr.headSha())); }
            public String base(String path) { return securityCheck.mask(gitHub.getFileContent(token, repo.getFullName(), path, pr.baseSha())); }
        });
        review.setChangedMethods(context.changedMethods().size());
        review.setContextChunksUsed(context.related().size());
        review.setContextSources(context.related().isEmpty() ? null
                : String.join("\n", context.related().stream().map(r -> r.label() + " " + r.title()).toList()));
        if (!context.available()) {
            notes.add("Repository context not available — build the knowledge base for deeper reviews.");
        }
        for (var finding : context.breakingChanges()) {
            review.addIssue(breakingIssue(finding, files));
        }

        // 4 + 5. AI review (diff + changed methods + related code), then the grounding guard
        String aiRisk = null;
        Optional<AiReviewResult> ai = aiReviewService.review(
                new ReviewPrompt(pr.title(), maskedDiff, context.changedMethodsText(), context.contextText()));
        if (ai.isPresent()) {
            AiReviewResult result = ai.get();
            review.setAiAvailable(true);
            review.setSummary(String.join("\n", result.summary()));
            review.setScore(result.score());
            aiRisk = result.aiRisk().name();

            List<AiIssue> issues = result.issues().stream().limit(props.maxIssues()).toList();
            Set<String> contextFiles = new HashSet<>();
            context.related().forEach(r -> { if (r.filePath() != null) contextFiles.add(r.filePath()); });
            GroundingGuard.ReviewCheck check = groundingGuard.checkReview(issues, files, context.refs(), contextFiles);
            review.setFindingsBlocked(check.blocked());
            for (AiIssue issue : check.kept()) {
                ReviewIssue entity = toEntity(issue);
                if (!files.containsKey(issue.file())) {
                    // breaking change reported at the caller (a file outside the PR): that's the "related" location
                    entity.setRelatedFile(issue.file());
                    entity.setRelatedLine(issue.line());
                    entity.setLineNumber(null);
                    entity.setEndLine(null);
                } else if (issue.relatedRef() != null) {
                    context.related().stream().filter(r -> r.label().equals(issue.relatedRef())).findFirst()
                            .ifPresent(r -> { entity.setRelatedFile(r.filePath()); entity.setRelatedLine(r.startLine()); });
                }
                // the rule already reported this caller? then don't show the same breaking change twice
                boolean duplicate = entity.getIssueType() == IssueType.BREAKING_CHANGE && review.getIssues().stream()
                        .anyMatch(i -> i.getSource() == IssueSource.RULE && Objects.equals(i.getRelatedFile(), entity.getRelatedFile()));
                if (!duplicate) review.addIssue(entity);
            }
        } else {
            notes.add("AI review not available right now — only the rule-based checks were run.");
        }

        // One-click fixes on the exact lines (GitHub "suggested changes")
        review.setSuggestionsPosted(suggestionService.post(token, repo.getFullName(), pr.number(), pr.headSha(), review));

        // 6. Risk
        boolean codeChanged = files.keySet().stream()
                .anyMatch(p -> RiskService.isCodeFile(p) && !RiskService.isTestFile(p));
        boolean testsChanged = files.keySet().stream().anyMatch(RiskService::isTestFile);
        int breaking = (int) review.getIssues().stream()
                .filter(i -> i.getIssueType() == IssueType.BREAKING_CHANGE).count();
        review.setBreakingChanges(breaking);
        RiskService.Result risk = riskService.assess(new RiskService.Input(
                review.getAlerts().size(), breaking, aiRisk,
                review.getLinesAdded() + review.getLinesRemoved(), codeChanged, testsChanged));
        review.setRiskLevel(risk.level());

        // 7. One summary comment per PR: update ours if it exists, else create it
        String body = commentBuilder.build(review, risk.reasons(), notes);
        review.setCommentUrl(upsertComment(token, repo.getFullName(), pr.number(), body));
    }

    /** Diff for the AI: secrets masked, line numbers added, cut at max-diff-chars. */
    private String buildMaskedDiff(Collection<FileDiff> files, List<String> notes) {
        StringBuilder diff = new StringBuilder();
        for (FileDiff f : files) {
            String part = "File: " + f.path() + " (" + f.status() + ")\n"
                    + securityCheck.maskFile(f.path(), DiffParser.withLineNumbers(f.patch())) + "\n";
            if (diff.length() + part.length() > props.maxDiffChars()) {
                diff.append(part, 0, Math.max(0, props.maxDiffChars() - diff.length()));
                notes.add("Large PR: only the first " + props.maxDiffChars()
                        + " characters of the diff were reviewed by the AI (partly reviewed).");
                break;
            }
            diff.append(part);
        }
        return diff.toString();
    }

    private String upsertComment(String token, String fullName, int prNumber, String body) {
        var mine = gitHub.listIssueComments(token, fullName, prNumber).stream()
                .filter(c -> c.body() != null && c.body().contains(CommentBuilder.MARKER))
                .findFirst();
        var saved = mine.isPresent()
                ? gitHub.updateIssueComment(token, fullName, mine.get().id(), body)
                : gitHub.createIssueComment(token, fullName, prNumber, body);
        return saved.htmlUrl();
    }

    private static ReviewIssue breakingIssue(BreakingChangeDetector.Finding f, Map<String, FileDiff> files) {
        ReviewIssue e = new ReviewIssue();
        e.setFileName(f.method().file());
        FileDiff diff = files.get(f.method().file());
        int line = f.method().headStartLine();
        e.setLineNumber(diff != null && diff.isAddedLine(line) ? line : null);
        e.setEndLine(e.getLineNumber());
        e.setIssueType(IssueType.BREAKING_CHANGE);
        e.setSource(IssueSource.RULE);
        e.setMessage(f.message());
        e.setSuggestionText("Update the call in " + f.callerClass() + "." + f.callerMethod()
                + ", or keep the old version as an overload.");
        e.setRelatedFile(f.callerFile());
        e.setRelatedLine(f.callerLine());
        return e;
    }

    private static ReviewIssue toEntity(AiIssue i) {
        ReviewIssue e = new ReviewIssue();
        e.setFileName(i.file());
        e.setLineNumber(i.line());
        e.setEndLine(i.line() == null ? null : (i.endLine() == null ? i.line() : i.endLine()));
        e.setIssueType(i.type());
        e.setSource(IssueSource.AI);
        e.setMessage(i.message());
        e.setSuggestionText(i.suggestion());
        e.setSuggestedCode(i.suggestedCode());
        return e;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}

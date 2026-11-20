package com.mergemate.service.build;

import com.mergemate.dto.BuildErrorExplanation;
import com.mergemate.entity.BuildError;
import com.mergemate.entity.BuildErrorType;
import com.mergemate.entity.GitRepo;
import com.mergemate.repository.BuildErrorRepository;
import com.mergemate.repository.GitRepoRepository;
import com.mergemate.service.AuthService;
import com.mergemate.service.ai.AiReviewService;
import com.mergemate.service.github.GitHubClient;
import com.mergemate.service.rag.ChunkingService;
import com.mergemate.service.rag.IndexingService;
import com.mergemate.service.security.SecurityCheckService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Explains a failed GitHub Actions build in simple English:
 * failed job log -> last 100 lines, no colours -> mask secrets -> AI -> PR comment -> save.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BuildErrorService {

    static final int LOG_LINES = 100;

    private final GitRepoRepository repoRepository;
    private final BuildErrorRepository buildErrorRepository;
    private final AuthService authService;
    private final GitHubClient gitHub;
    private final SecurityCheckService securityCheck;
    private final AiReviewService ai;
    private final IndexingService indexingService;
    private final ChunkingService chunking;

    @Async
    public void explainAsync(Long repoId, WorkflowRunEvent run) {
        try {
            explain(repoId, run);
        } catch (Exception e) {
            log.error("Explaining run {} failed", run.runId(), e);
        }
    }

    /** Returns the saved explanation, or empty if this run was already explained. */
    public Optional<BuildError> explain(Long repoId, WorkflowRunEvent run) {
        if (buildErrorRepository.existsByRunId(run.runId())) {
            log.info("Run {} already explained - skipping", run.runId());
            return Optional.empty();
        }
        GitRepo repo = repoRepository.findWithUserById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown repository " + repoId));
        String token = authService.getGitHubToken(repo.getUser());

        GitHubClient.JobLog jobLog = gitHub.getFailedJobLog(token, repo.getFullName(), run.runId());
        String jobName = jobLog == null ? "build" : jobLog.jobName();
        String cleanLog = securityCheck.mask(BuildLogCleaner.lastLines(jobLog == null ? null : jobLog.log(), LOG_LINES));

        BuildErrorExplanation explanation = ai.explainBuild(run.workflowName(), jobName, cleanLog)
                .orElse(new BuildErrorExplanation(BuildErrorType.OTHER,
                        "The \"" + jobName + "\" job failed.",
                        "MergeMate could not explain this failure automatically right now.",
                        "Open the run on GitHub and look for the first error in the log."));

        BuildError error = new BuildError();
        error.setRepo(repo);
        error.setPrNumber(run.prNumber());
        error.setRunId(run.runId());
        error.setWorkflowName(run.workflowName());
        error.setJobName(jobName);
        error.setErrorType(explanation.errorType());
        error.setExplanation(explanation.whatFailed() + "\n" + explanation.why());
        error.setFix(explanation.howToFix());
        error.setRunUrl(run.runUrl());

        if (run.prNumber() != null) {
            var comment = gitHub.createIssueComment(token, repo.getFullName(), run.prNumber(),
                    commentBody(run, jobName, explanation));
            error.setCommentUrl(comment.htmlUrl());
        }
        BuildError saved = buildErrorRepository.save(error);
        try {
            indexingService.addChunk(repoId, chunking.buildErrorChunk(repoId, saved));
        } catch (Exception e) {
            log.warn("Could not add build error {} to the knowledge base: {}", saved.getId(), e.getMessage());
        }
        return Optional.of(saved);
    }

    static String commentBody(WorkflowRunEvent run, String jobName, BuildErrorExplanation e) {
        return "<!-- mergemate-build:" + run.runId() + " -->\n"
                + "## 🛠️ MergeMate: build failed — " + label(e.errorType()) + "\n"
                + "**Workflow:** " + run.workflowName() + " · **Job:** " + jobName
                + (run.runUrl().isBlank() ? "" : " · [View run](" + run.runUrl() + ")") + "\n\n"
                + "**What failed:** " + e.whatFailed() + "\n\n"
                + "**Why:** " + e.why() + "\n\n"
                + "**How to fix:** " + e.howToFix() + "\n\n"
                + "<sub>Explained from the last " + LOG_LINES + " lines of the log (secrets masked).</sub>\n";
    }

    private static String label(BuildErrorType type) {
        return switch (type) {
            case TEST_FAILURE -> "a test failed";
            case COMPILE_ERROR -> "the code doesn't compile";
            case DEPENDENCY_ERROR -> "a dependency is missing";
            case LINT_ERROR -> "a style check failed";
            case TIMEOUT -> "the job timed out";
            case OTHER -> "see the explanation";
        };
    }
}

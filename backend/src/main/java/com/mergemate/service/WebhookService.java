package com.mergemate.service;

import com.mergemate.entity.GitRepo;
import com.mergemate.exception.ApiException;
import com.mergemate.repository.GitRepoRepository;
import com.mergemate.security.WebhookSignature;
import com.mergemate.entity.IndexStatus;
import com.mergemate.service.build.BuildErrorService;
import com.mergemate.service.rag.IndexingService;
import com.mergemate.service.build.WorkflowRunEvent;
import com.mergemate.service.review.PullRequestEvent;
import com.mergemate.service.review.PullRequestReviewService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

/**
 * Checks the signature of a GitHub webhook and decides what to do with it.
 * The slow work (review, re-index, build explanation) runs in the background
 * so GitHub gets a reply within its 10-second timeout.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    private static final Set<String> REVIEW_ACTIONS = Set.of("opened", "synchronize", "reopened");

    private final GitRepoRepository repoRepository;
    private final ObjectMapper objectMapper;
    private final PullRequestReviewService reviewService;
    private final BuildErrorService buildErrorService;
    private final IndexingService indexingService;

    public WebhookAction handle(Long repoId, String event, String signature, byte[] body) {
        // Unknown repo and wrong signature get the same 401, so outsiders can't
        // find out which repository ids exist.
        GitRepo repo = repoRepository.findById(repoId).orElse(null);
        if (repo == null || !WebhookSignature.isValid(repo.getWebhookSecret(), body, signature)) {
            log.warn("Rejected webhook for repo {}: {}", repoId, repo == null ? "unknown repo" : "bad signature");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }

        JsonNode payload = objectMapper.readTree(body);
        WebhookAction action = route(event, payload);
        log.info("Webhook for {} event={} -> {}", repo.getFullName(), event, action);

        // Slow work runs in the background (@Async)
        switch (action) {
            case REVIEW -> reviewService.reviewAsync(repoId, PullRequestEvent.from(payload));
            case EXPLAIN_BUILD -> buildErrorService.explainAsync(repoId, WorkflowRunEvent.from(payload));
            case REINDEX -> {
                // a merged PR changed the default branch: refresh the knowledge base if it was built before
                if (repo.getIndexStatus() == IndexStatus.READY || repo.getIndexStatus() == IndexStatus.FAILED) {
                    indexingService.markIndexing(repoId);
                    indexingService.indexAsync(repoId);
                }
            }
            default -> { }
        }
        return action;
    }

    /** Pure routing rule, kept separate so it is easy to test and explain. */
    static WebhookAction route(String event, JsonNode payload) {
        if (event == null) {
            return WebhookAction.IGNORED;
        }
        String action = payload.path("action").asString("");
        return switch (event) {
            case "ping" -> WebhookAction.PING;
            case "pull_request" -> {
                if (REVIEW_ACTIONS.contains(action)) yield WebhookAction.REVIEW;
                if ("closed".equals(action) && payload.path("pull_request").path("merged").asBoolean(false)) {
                    yield WebhookAction.REINDEX;
                }
                yield WebhookAction.IGNORED;
            }
            case "workflow_run" -> {
                String conclusion = payload.path("workflow_run").path("conclusion").asString("");
                yield "completed".equals(action) && "failure".equals(conclusion)
                        ? WebhookAction.EXPLAIN_BUILD : WebhookAction.IGNORED;
            }
            default -> WebhookAction.IGNORED;
        };
    }
}

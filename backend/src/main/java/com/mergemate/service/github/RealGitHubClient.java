package com.mergemate.service.github;

import com.mergemate.exception.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/** Calls the real GitHub REST API (used when app.github.fake=false). */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.github.fake", havingValue = "false")
@RequiredArgsConstructor
public class RealGitHubClient implements GitHubClient {

    private final RestClient gitHubRestClient;

    @Override
    public List<GitHubRepo> listUserRepos(String token) {
        return gitHubRestClient.get()
                .uri("/user/repos?per_page=100&sort=updated&affiliation=owner,collaborator,organization_member")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .body(new ParameterizedTypeReference<List<GitHubRepo>>() {});
    }

    @Override
    public GitHubRepo getRepo(String token, String fullName) {
        try {
            return gitHubRestClient.get()
                    .uri("/repos/" + fullName)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(GitHubRepo.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Repository " + fullName + " not found on GitHub");
        }
    }

    @Override
    public long createWebhook(String token, String fullName, String url, String secret) {
        var body = Map.of(
                "name", "web",
                "active", true,
                "events", List.of("pull_request", "workflow_run"),
                "config", Map.of("url", url, "content_type", "json", "secret", secret, "insecure_ssl", "0"));
        try {
            Map<?, ?> hook = gitHubRestClient.post()
                    .uri("/repos/" + fullName + "/hooks")
                    .header("Authorization", "Bearer " + token)
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            return ((Number) hook.get("id")).longValue();
        } catch (HttpClientErrorException e) {
            // e.g. 422 "url is not supported because it isn't reachable over the public Internet"
            log.warn("Creating webhook for {} failed: {}", fullName, e.getResponseBodyAsString());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "GitHub refused the webhook: " + githubMessage(e));
        }
    }

    @Override
    public void deleteWebhook(String token, String fullName, long hookId) {
        gitHubRestClient.delete()
                .uri("/repos/" + fullName + "/hooks/" + hookId)
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public List<PrFile> listPullRequestFiles(String token, String fullName, int prNumber) {
        // GitHub returns at most 100 files per page; 3 pages = 300 files is plenty for a review
        List<PrFile> all = new java.util.ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            List<PrFile> batch = gitHubRestClient.get()
                    .uri("/repos/" + fullName + "/pulls/" + prNumber + "/files?per_page=100&page=" + page)
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<PrFile>>() {});
            if (batch == null || batch.isEmpty()) break;
            all.addAll(batch);
            if (batch.size() < 100) break;
        }
        return all;
    }

    @Override
    public List<IssueComment> listIssueComments(String token, String fullName, int prNumber) {
        return gitHubRestClient.get()
                .uri("/repos/" + fullName + "/issues/" + prNumber + "/comments?per_page=100")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .body(new ParameterizedTypeReference<List<IssueComment>>() {});
    }

    @Override
    public IssueComment createIssueComment(String token, String fullName, int prNumber, String body) {
        return gitHubRestClient.post()
                .uri("/repos/" + fullName + "/issues/" + prNumber + "/comments")
                .header("Authorization", "Bearer " + token)
                .body(Map.of("body", body))
                .retrieve()
                .body(IssueComment.class);
    }

    @Override
    public IssueComment updateIssueComment(String token, String fullName, long commentId, String body) {
        return gitHubRestClient.patch()
                .uri("/repos/" + fullName + "/issues/comments/" + commentId)
                .header("Authorization", "Bearer " + token)
                .body(Map.of("body", body))
                .retrieve()
                .body(IssueComment.class);
    }

    @Override
    public void createReview(String token, String fullName, int prNumber, String commitSha, List<InlineComment> comments) {
        List<Map<String, Object>> list = new java.util.ArrayList<>();
        for (InlineComment c : comments) {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("path", c.path());
            m.put("line", c.line());
            m.put("side", "RIGHT");   // the new version of the file
            if (c.startLine() != null && c.startLine() < c.line()) {
                m.put("start_line", c.startLine());
                m.put("start_side", "RIGHT");
            }
            m.put("body", c.body());
            list.add(m);
        }
        gitHubRestClient.post()
                .uri("/repos/" + fullName + "/pulls/" + prNumber + "/reviews")
                .header("Authorization", "Bearer " + token)
                .body(Map.of("commit_id", commitSha, "event", "COMMENT",
                        "body", "💡 MergeMate suggestions — click **Commit suggestion** to apply one.",
                        "comments", list))
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public RepoTree getTree(String token, String fullName, String branch) {
        Map<?, ?> branchInfo = gitHubRestClient.get()
                .uri("/repos/" + fullName + "/branches/" + branch)
                .header("Authorization", "Bearer " + token)
                .retrieve().body(Map.class);
        String sha = (String) ((Map<?, ?>) branchInfo.get("commit")).get("sha");

        Map<?, ?> tree = gitHubRestClient.get()
                .uri("/repos/" + fullName + "/git/trees/" + sha + "?recursive=1")
                .header("Authorization", "Bearer " + token)
                .retrieve().body(Map.class);
        List<TreeFile> files = new java.util.ArrayList<>();
        for (Object o : (List<?>) tree.get("tree")) {
            Map<?, ?> entry = (Map<?, ?>) o;
            if ("blob".equals(entry.get("type"))) {
                files.add(new TreeFile((String) entry.get("path"),
                        entry.get("size") == null ? 0 : ((Number) entry.get("size")).longValue()));
            }
        }
        return new RepoTree(sha, files);
    }

    @Override
    public String getFileContent(String token, String fullName, String path, String ref) {
        java.net.URI uri = java.net.URI.create("https://api.github.com/repos/" + fullName + "/contents/"
                + org.springframework.web.util.UriUtils.encodePath(path, java.nio.charset.StandardCharsets.UTF_8)
                + "?ref=" + org.springframework.web.util.UriUtils.encodeQueryParam(ref, java.nio.charset.StandardCharsets.UTF_8));
        try {
            return gitHubRestClient.get().uri(uri)
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github.raw+json")   // the file itself, not JSON
                    .retrieve().body(String.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    @Override
    public JobLog getFailedJobLog(String token, String fullName, long runId) {
        Map<?, ?> jobs = gitHubRestClient.get()
                .uri("/repos/" + fullName + "/actions/runs/" + runId + "/jobs?filter=latest")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .body(Map.class);
        List<?> list = jobs == null ? List.of() : (List<?>) jobs.get("jobs");
        for (Object o : list) {
            Map<?, ?> job = (Map<?, ?>) o;
            if ("failure".equals(job.get("conclusion"))) {
                long jobId = ((Number) job.get("id")).longValue();
                return new JobLog((String) job.get("name"), downloadJobLog(token, fullName, jobId));
            }
        }
        return null;
    }

    /** GitHub answers with a redirect to a short-lived download link for the log text. */
    private String downloadJobLog(String token, String fullName, long jobId) {
        var response = gitHubRestClient.get()
                .uri("/repos/" + fullName + "/actions/jobs/" + jobId + "/logs")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .toEntity(String.class);
        if (response.getStatusCode().is3xxRedirection() && response.getHeaders().getLocation() != null) {
            return RestClient.create().get().uri(response.getHeaders().getLocation())
                    .retrieve().body(String.class);
        }
        return response.getBody();
    }

    /** Pulls the human-readable part out of GitHub's error JSON. */
    private static String githubMessage(HttpClientErrorException e) {
        String body = e.getResponseBodyAsString();
        int i = body.lastIndexOf("\"message\":\"");
        if (i < 0) return e.getStatusText();
        int start = i + 11;
        int end = body.indexOf('"', start);
        return end > start ? body.substring(start, end) : e.getStatusText();
    }
}

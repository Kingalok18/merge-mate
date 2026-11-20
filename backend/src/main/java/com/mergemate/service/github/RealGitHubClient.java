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

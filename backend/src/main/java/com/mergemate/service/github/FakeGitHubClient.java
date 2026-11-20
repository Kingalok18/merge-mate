package com.mergemate.service.github;

import com.mergemate.exception.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pretends to be GitHub, for tests and offline demos (app.github.fake=true).
 * "demo-user/sample-shop" is backed by sample-data/sample-repo.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.github.fake", havingValue = "true", matchIfMissing = true)
public class FakeGitHubClient implements GitHubClient {

    public static final String SAMPLE_REPO = "demo-user/sample-shop";

    private static final List<GitHubRepo> REPOS = List.of(
            new GitHubRepo(SAMPLE_REPO, false, "main", "Tiny Spring Boot shop used for the MergeMate demo",
                    new GitHubRepo.Permissions(true, true)),
            new GitHubRepo("demo-user/notes-app", true, "main", "A private notes app",
                    new GitHubRepo.Permissions(true, true)),
            new GitHubRepo("acme-corp/company-website", false, "master", "Repo you can read but not administer",
                    new GitHubRepo.Permissions(false, false)));

    private final AtomicLong nextHookId = new AtomicLong(1000);

    @Override
    public List<GitHubRepo> listUserRepos(String token) {
        return REPOS;
    }

    @Override
    public GitHubRepo getRepo(String token, String fullName) {
        return REPOS.stream().filter(r -> r.fullName().equalsIgnoreCase(fullName)).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "Repository " + fullName + " not found on GitHub"));
    }

    @Override
    public long createWebhook(String token, String fullName, String url, String secret) {
        long id = nextHookId.incrementAndGet();
        log.info("[fake GitHub] created webhook {} for {} -> {}", id, fullName, url);
        return id;
    }

    @Override
    public void deleteWebhook(String token, String fullName, long hookId) {
        log.info("[fake GitHub] deleted webhook {} for {}", hookId, fullName);
    }
}

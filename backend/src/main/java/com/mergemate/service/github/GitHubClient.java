package com.mergemate.service.github;

import java.util.List;

/**
 * Everything MergeMate needs from GitHub. Each call uses the token of the
 * user who owns the repository, so MergeMate acts on that user's behalf.
 *
 * RealGitHubClient calls api.github.com; FakeGitHubClient serves the sample data
 * (used when app.github.fake=true, in tests and offline).
 */
public interface GitHubClient {

    /** Repositories the user owns or can access. */
    List<GitHubRepo> listUserRepos(String token);

    /** One repository, or throws ApiException(404) if it doesn't exist / no access. */
    GitHubRepo getRepo(String token, String fullName);

    /** Creates a webhook for pull_request + workflow_run events; returns the hook id. */
    long createWebhook(String token, String fullName, String url, String secret);

    void deleteWebhook(String token, String fullName, long hookId);
}

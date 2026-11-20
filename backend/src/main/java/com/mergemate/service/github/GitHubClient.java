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

    /** Changed files of a pull request, each with its unified-diff "patch". */
    List<PrFile> listPullRequestFiles(String token, String fullName, int prNumber);

    /** Comments in the PR's conversation tab. */
    List<IssueComment> listIssueComments(String token, String fullName, int prNumber);

    /** Posts a comment and returns it (with its html_url). */
    IssueComment createIssueComment(String token, String fullName, int prNumber, String body);

    IssueComment updateIssueComment(String token, String fullName, long commentId, String body);

    /** All files of a branch (Git Trees API, recursive) and the commit they belong to. */
    RepoTree getTree(String token, String fullName, String branch);

    /** A file's text at a branch or commit, or null if it doesn't exist there. */
    String getFileContent(String token, String fullName, String path, String ref);

    record TreeFile(String path, long size) {}

    record RepoTree(String commitSha, List<TreeFile> files) {}

    /** Log of the first failed job of a workflow run, or null if there is none. */
    JobLog getFailedJobLog(String token, String fullName, long runId);

    record JobLog(String jobName, String log) {}

    record PrFile(String filename, String status, int additions, int deletions, String patch) {}

    record IssueComment(long id, String body, @com.fasterxml.jackson.annotation.JsonProperty("html_url") String htmlUrl) {}
}

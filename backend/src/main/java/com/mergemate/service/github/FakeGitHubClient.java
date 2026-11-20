package com.mergemate.service.github;

import com.mergemate.exception.ApiException;
import com.mergemate.service.code.DiffParser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pretends to be GitHub, for tests and offline demos (app.github.fake=true).
 * - "demo-user/sample-shop" is backed by sample-data/sample-repo
 * - pull request N is the fixture in sample-data/prs/<name>/ whose webhook.json has "number": N
 * - comments are kept in memory so we can check they are updated, not duplicated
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

    private final AtomicLong nextId = new AtomicLong(1000);
    private final Map<Integer, Resource> fixturesByPrNumber = new HashMap<>();
    public static final String SAMPLE_BASE_SHA = "ba5e000000000000000000000000000000000001";

    private final Map<Long, Resource> logsByRunId = new HashMap<>();
    private final Map<String, Resource> headFolders = new HashMap<>();
    private final Map<String, Resource> sampleFiles = new TreeMap<>();
    private final Map<String, List<IssueComment>> comments = new ConcurrentHashMap<>();
    private final Map<String, List<InlineComment>> reviews = new ConcurrentHashMap<>();

    public FakeGitHubClient(ObjectMapper objectMapper) throws IOException {
        var resolver = new PathMatchingResourcePatternResolver();
        for (Resource webhook : resolver.getResources("classpath*:sample-data/prs/*/webhook.json")) {
            int number = objectMapper.readTree(webhook.getContentAsByteArray()).path("number").asInt();
            fixturesByPrNumber.put(number, webhook.createRelative("diff.patch"));
        }
        // PR head commits: files changed by the PR live in prs/<name>/head/
        for (Resource webhook : resolver.getResources("classpath*:sample-data/prs/*/webhook.json")) {
            String headSha = objectMapper.readTree(webhook.getContentAsByteArray())
                    .path("pull_request").path("head").path("sha").asString();
            headFolders.put(headSha, webhook.createRelative("head/"));
        }
        // the sample repository on the default branch
        Resource root = resolver.getResource("classpath:sample-data/sample-repo/");
        String rootUrl = root.getURL().toString();
        for (Resource r : resolver.getResources("classpath*:sample-data/sample-repo/**")) {
            String url = r.getURL().toString();
            if (r.isReadable() && !url.endsWith("/") && url.startsWith(rootUrl)) {
                sampleFiles.put(url.substring(rootUrl.length()), r);
            }
        }
        // failed builds: sample-data/build-logs/<name>/webhook.json + job.log
        for (Resource webhook : resolver.getResources("classpath*:sample-data/build-logs/*/webhook.json")) {
            long runId = objectMapper.readTree(webhook.getContentAsByteArray()).path("workflow_run").path("id").asLong();
            logsByRunId.put(runId, webhook.createRelative("job.log"));
        }
    }

    @Override
    public void createReview(String token, String fullName, int prNumber, String commitSha, List<InlineComment> comments) {
        reviews.computeIfAbsent(key(fullName, prNumber), k -> new CopyOnWriteArrayList<>()).addAll(comments);
        log.info("[fake GitHub] review with {} inline comment(s) on {}#{}", comments.size(), fullName, prNumber);
    }

    /** Inline comments posted on a PR (for tests). */
    public List<InlineComment> inlineComments(String fullName, int prNumber) {
        return List.copyOf(reviews.getOrDefault(key(fullName, prNumber), List.of()));
    }

    @Override
    public RepoTree getTree(String token, String fullName, String branch) {
        if (!SAMPLE_REPO.equalsIgnoreCase(fullName)) {
            return new RepoTree(SAMPLE_BASE_SHA, List.of());
        }
        List<TreeFile> files = new ArrayList<>();
        sampleFiles.forEach((path, r) -> {
            try {
                files.add(new TreeFile(path, r.contentLength()));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        return new RepoTree(SAMPLE_BASE_SHA, files);
    }

    /** At a PR's head commit, files from prs/<name>/head/ win; everything else comes from sample-repo. */
    @Override
    public String getFileContent(String token, String fullName, String path, String ref) {
        try {
            Resource head = headFolders.get(ref);
            if (head != null) {
                Resource changed = head.createRelative(path);
                if (changed.exists()) return changed.getContentAsString(StandardCharsets.UTF_8);
                Resource deleted = head.createRelative("../deleted.txt");
                if (deleted.exists() && deleted.getContentAsString(StandardCharsets.UTF_8).lines().anyMatch(path::equals)) {
                    return null;
                }
            }
            Resource base = sampleFiles.get(path);
            return base == null ? null : base.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public JobLog getFailedJobLog(String token, String fullName, long runId) {
        Resource log = logsByRunId.get(runId);
        if (log == null) return null;
        try {
            return new JobLog("build", log.getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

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
        long id = nextId.incrementAndGet();
        log.info("[fake GitHub] created webhook {} for {} -> {}", id, fullName, url);
        return id;
    }

    @Override
    public void deleteWebhook(String token, String fullName, long hookId) {
        log.info("[fake GitHub] deleted webhook {} for {}", hookId, fullName);
    }

    @Override
    public List<PrFile> listPullRequestFiles(String token, String fullName, int prNumber) {
        Resource diff = fixturesByPrNumber.get(prNumber);
        if (diff == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "[fake GitHub] no sample PR #" + prNumber);
        }
        try {
            return DiffParser.splitGitDiff(diff.getContentAsString(StandardCharsets.UTF_8)).stream()
                    .map(f -> {
                        var parsed = DiffParser.parse(f.path(), f.status(), f.patch());
                        return new PrFile(f.path(), f.status(), parsed.linesAdded(), parsed.linesRemoved(), f.patch());
                    })
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public List<IssueComment> listIssueComments(String token, String fullName, int prNumber) {
        return List.copyOf(comments.getOrDefault(key(fullName, prNumber), List.of()));
    }

    @Override
    public IssueComment createIssueComment(String token, String fullName, int prNumber, String body) {
        long id = nextId.incrementAndGet();
        var comment = new IssueComment(id, body,
                "https://github.com/" + fullName + "/pull/" + prNumber + "#issuecomment-" + id);
        comments.computeIfAbsent(key(fullName, prNumber), k -> new CopyOnWriteArrayList<>()).add(comment);
        log.info("[fake GitHub] created comment {} on {}#{}", id, fullName, prNumber);
        return comment;
    }

    @Override
    public IssueComment updateIssueComment(String token, String fullName, long commentId, String body) {
        for (List<IssueComment> list : comments.values()) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id() == commentId) {
                    var updated = new IssueComment(commentId, body, list.get(i).htmlUrl());
                    list.set(i, updated);
                    log.info("[fake GitHub] updated comment {}", commentId);
                    return updated;
                }
            }
        }
        throw new ApiException(HttpStatus.NOT_FOUND, "[fake GitHub] no comment " + commentId);
    }

    private static String key(String fullName, int prNumber) {
        return fullName + "#" + prNumber;
    }
}

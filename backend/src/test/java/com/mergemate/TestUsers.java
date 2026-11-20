package com.mergemate;

import com.mergemate.dto.GitHubProfile;
import com.mergemate.entity.User;
import com.mergemate.service.AuthService;

import java.util.concurrent.atomic.AtomicLong;

/** Creates distinct users for integration tests (all tests share one test database). */
public final class TestUsers {

    private static final AtomicLong NEXT_GITHUB_ID = new AtomicLong(System.nanoTime() % 1_000_000_000L);

    private TestUsers() {}

    public record Login(User user, String bearer) {}

    public static Login create(AuthService authService, String login) {
        long githubId = NEXT_GITHUB_ID.incrementAndGet();
        User user = authService.loginWithGitHub(
                new GitHubProfile(githubId, login + githubId, login, null, null), null);
        return new Login(user, "Bearer " + authService.issueToken(user).token());
    }
}

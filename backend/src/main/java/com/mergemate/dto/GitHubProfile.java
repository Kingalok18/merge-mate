package com.mergemate.dto;

/** The parts of a GitHub user profile that MergeMate keeps. */
public record GitHubProfile(Long githubId, String login, String name, String email, String avatarUrl) {}

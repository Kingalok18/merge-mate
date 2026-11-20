package com.mergemate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Limits for a review ("app.review.*" in application.yml). */
@ConfigurationProperties(prefix = "app.review")
public record ReviewProperties(
        int maxIssues,
        int maxInlineSuggestions,
        int maxContextChunks,
        int maxContextChars,
        int maxDiffChars) {}

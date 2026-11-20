package com.mergemate.service.review;

import tools.jackson.databind.JsonNode;

/** The parts of a pull_request webhook that the review needs. */
public record PullRequestEvent(int number, String title, String author, String headSha,
                               String baseSha, String htmlUrl) {

    public static PullRequestEvent from(JsonNode payload) {
        JsonNode pr = payload.path("pull_request");
        return new PullRequestEvent(
                pr.path("number").asInt(payload.path("number").asInt()),
                pr.path("title").asString(""),
                pr.path("user").path("login").asString(""),
                pr.path("head").path("sha").asString(""),
                pr.path("base").path("sha").asString(""),
                pr.path("html_url").asString(""));
    }
}

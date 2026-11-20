package com.mergemate.service;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookRoutingTest {

    private final JsonMapper json = JsonMapper.builder().build();

    private JsonNode parse(String s) {
        return json.readTree(s);
    }

    @Test
    void openedSynchronizeAndReopenedPullRequestsAreReviewed() {
        for (String action : new String[]{"opened", "synchronize", "reopened"}) {
            assertThat(WebhookService.route("pull_request", parse("{\"action\":\"" + action + "\"}")))
                    .isEqualTo(WebhookAction.REVIEW);
        }
    }

    @Test
    void mergedPullRequestTriggersReindex() {
        var payload = parse("{\"action\":\"closed\",\"pull_request\":{\"merged\":true}}");
        assertThat(WebhookService.route("pull_request", payload)).isEqualTo(WebhookAction.REINDEX);
    }

    @Test
    void closedWithoutMergeIsIgnored() {
        var payload = parse("{\"action\":\"closed\",\"pull_request\":{\"merged\":false}}");
        assertThat(WebhookService.route("pull_request", payload)).isEqualTo(WebhookAction.IGNORED);
    }

    @Test
    void failedWorkflowRunIsExplained() {
        var payload = parse("{\"action\":\"completed\",\"workflow_run\":{\"conclusion\":\"failure\"}}");
        assertThat(WebhookService.route("workflow_run", payload)).isEqualTo(WebhookAction.EXPLAIN_BUILD);
    }

    @Test
    void successfulWorkflowRunIsIgnored() {
        var payload = parse("{\"action\":\"completed\",\"workflow_run\":{\"conclusion\":\"success\"}}");
        assertThat(WebhookService.route("workflow_run", payload)).isEqualTo(WebhookAction.IGNORED);
    }

    @Test
    void pingAndOtherEvents() {
        assertThat(WebhookService.route("ping", parse("{}"))).isEqualTo(WebhookAction.PING);
        assertThat(WebhookService.route("push", parse("{}"))).isEqualTo(WebhookAction.IGNORED);
        assertThat(WebhookService.route(null, parse("{}"))).isEqualTo(WebhookAction.IGNORED);
        assertThat(WebhookService.route("pull_request", parse("{\"action\":\"labeled\"}")))
                .isEqualTo(WebhookAction.IGNORED);
    }
}

package com.mergemate.service.build;

import tools.jackson.databind.JsonNode;

/** The parts of a workflow_run webhook that the build explainer needs. */
public record WorkflowRunEvent(long runId, String workflowName, String runUrl, Integer prNumber) {

    public static WorkflowRunEvent from(JsonNode payload) {
        JsonNode run = payload.path("workflow_run");
        JsonNode prs = run.path("pull_requests");
        Integer pr = prs.isArray() && !prs.isEmpty() ? prs.get(0).path("number").asInt() : null;
        return new WorkflowRunEvent(run.path("id").asLong(), run.path("name").asString("CI"),
                run.path("html_url").asString(""), pr);
    }
}

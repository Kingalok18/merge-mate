package com.mergemate.service;

/** What MergeMate decided to do with a webhook event. */
public enum WebhookAction {
    REVIEW,          // pull_request opened / synchronize / reopened
    REINDEX,         // pull_request closed and merged -> update the knowledge base
    EXPLAIN_BUILD,   // workflow_run finished with conclusion = failure
    PING,            // GitHub's test event when a webhook is created
    IGNORED
}

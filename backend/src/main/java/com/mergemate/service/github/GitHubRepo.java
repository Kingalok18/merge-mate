package com.mergemate.service.github;

import com.fasterxml.jackson.annotation.JsonProperty;

/** The fields MergeMate uses from GitHub's repository JSON. */
public record GitHubRepo(
        @JsonProperty("full_name") String fullName,
        @JsonProperty("private") boolean privateRepo,
        @JsonProperty("default_branch") String defaultBranch,
        String description,
        Permissions permissions) {

    public record Permissions(boolean admin, boolean push) {}

    /** Creating a webhook needs admin rights on the repo. */
    public boolean isAdmin() {
        return permissions != null && permissions.admin();
    }
}

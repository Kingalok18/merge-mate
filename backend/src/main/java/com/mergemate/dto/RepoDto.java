package com.mergemate.dto;

import com.mergemate.entity.GitRepo;

import java.time.LocalDateTime;

/** A connected repository as shown on the Repositories page. */
public record RepoDto(
        Long id,
        String fullName,
        String defaultBranch,
        boolean privateRepo,
        String webhookUrl,
        String webhookSecret,
        boolean webhookActive,
        String webhookError,
        String indexStatus,
        int chunkCount,
        long methodCount,
        long callLinkCount,
        LocalDateTime lastIndexedAt,
        String lastIndexedSha,
        LocalDateTime createdAt) {

    public static RepoDto from(GitRepo r, String publicUrl, long methodCount, long callLinkCount) {
        return new RepoDto(r.getId(), r.getFullName(), r.getDefaultBranch(), r.isPrivateRepo(),
                webhookUrl(publicUrl, r.getId()), r.getWebhookSecret(),
                r.getWebhookId() != null, r.getWebhookError(),
                r.getIndexStatus().name(), r.getChunkCount(), methodCount, callLinkCount,
                r.getLastIndexedAt(), r.getLastIndexedSha(), r.getCreatedAt());
    }

    public static String webhookUrl(String publicUrl, Long repoId) {
        return publicUrl + "/api/webhook/" + repoId;
    }
}

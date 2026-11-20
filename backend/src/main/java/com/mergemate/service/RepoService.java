package com.mergemate.service;

import com.mergemate.config.AppProperties;
import com.mergemate.dto.AvailableRepoDto;
import com.mergemate.dto.RepoDto;
import com.mergemate.entity.GitRepo;
import com.mergemate.entity.User;
import com.mergemate.exception.ApiException;
import com.mergemate.entity.ChunkType;
import com.mergemate.repository.*;
import org.springframework.transaction.support.TransactionTemplate;
import com.mergemate.service.github.GitHubClient;
import com.mergemate.service.github.GitHubRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RepoService {

    private final GitRepoRepository repoRepository;
    private final UserRepository userRepository;
    private final GitHubClient gitHub;
    private final AuthService authService;
    private final AppProperties props;
    private final RagChunkRepository chunkRepository;
    private final CodeReferenceRepository referenceRepository;
    private final ChatMessageRepository chatRepository;
    private final TransactionTemplate tx;
    private final SecureRandom random = new SecureRandom();

    public List<RepoDto> listMyRepos(Long userId) {
        return repoRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(r -> toDto(r))
                .toList();
    }

    /** The user's GitHub repositories, marked as addable / already added. */
    public List<AvailableRepoDto> listAvailable(Long userId) {
        User user = getUser(userId);
        Set<String> added = repoRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(GitRepo::getFullName).collect(Collectors.toSet());
        return gitHub.listUserRepos(authService.getGitHubToken(user)).stream()
                .map(r -> new AvailableRepoDto(r.fullName(), r.privateRepo(), r.description(),
                        r.isAdmin(), added.contains(r.fullName())))
                .toList();
    }

    /**
     * Adds a repository: checks it on GitHub, saves it with a random secret
     * and creates the webhook. If the webhook can't be created, the repo is
     * still saved and the error is shown so the user can retry.
     * (Not @Transactional on purpose: GitHub calls can be slow and shouldn't
     * hold a database connection; each save() is its own small transaction.)
     */
    public RepoDto addRepo(Long userId, String fullName) {
        User user = getUser(userId);
        String token = authService.getGitHubToken(user);

        GitHubRepo ghRepo = gitHub.getRepo(token, fullName);
        if (!ghRepo.isAdmin()) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "You need admin rights on " + ghRepo.fullName() + " so MergeMate can add a webhook");
        }
        if (repoRepository.existsByUserIdAndFullName(userId, ghRepo.fullName())) {
            throw new ApiException(HttpStatus.CONFLICT, ghRepo.fullName() + " is already added");
        }

        GitRepo repo = new GitRepo();
        repo.setUser(user);
        repo.setFullName(ghRepo.fullName());
        repo.setDefaultBranch(ghRepo.defaultBranch());
        repo.setPrivateRepo(ghRepo.privateRepo());
        repo.setWebhookSecret(newSecret());
        repo = repoRepository.save(repo);   // need the id for the webhook URL

        createWebhook(repo, token);
        return toDto(repoRepository.save(repo));
    }

    /** Creates the webhook again (e.g. after PUBLIC_URL changed to a new ngrok address). */
    public RepoDto reconnectWebhook(Long userId, Long repoId) {
        GitRepo repo = getOwnedRepo(userId, repoId);
        String token = authService.getGitHubToken(getUser(userId));
        deleteWebhookQuietly(repo, token);
        createWebhook(repo, token);
        return toDto(repoRepository.save(repo));
    }

    public void deleteRepo(Long userId, Long repoId) {
        GitRepo repo = getOwnedRepo(userId, repoId);
        deleteWebhookQuietly(repo, authService.getGitHubToken(getUser(userId)));
        tx.executeWithoutResult(s -> {
            chunkRepository.deleteByRepoId(repoId);       // knowledge base, call map and chat history
            referenceRepository.deleteByRepoId(repoId);   // are linked by repo id only
            chatRepository.deleteByRepoId(repoId);
            repoRepository.delete(repoRepository.getReferenceById(repoId));   // reviews + build errors cascade
        });
    }

    public RepoDto toDto(GitRepo r) {
        return RepoDto.from(r, props.publicUrl(),
                chunkRepository.countByRepoIdAndChunkType(r.getId(), ChunkType.METHOD),
                referenceRepository.countByRepoId(r.getId()));
    }

    /** Loads a repo and checks it belongs to the user (403 otherwise). */
    public GitRepo getOwnedRepo(Long userId, Long repoId) {
        GitRepo repo = repoRepository.findById(repoId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Repository not found"));
        if (!Objects.equals(repo.getUser().getId(), userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This repository belongs to another user");
        }
        return repo;
    }

    private void createWebhook(GitRepo repo, String token) {
        String url = RepoDto.webhookUrl(props.publicUrl(), repo.getId());
        try {
            repo.setWebhookId(gitHub.createWebhook(token, repo.getFullName(), url, repo.getWebhookSecret()));
            repo.setWebhookError(null);
        } catch (ApiException e) {
            repo.setWebhookId(null);
            repo.setWebhookError(e.getMessage());
        }
    }

    private void deleteWebhookQuietly(GitRepo repo, String token) {
        if (repo.getWebhookId() == null) return;
        try {
            gitHub.deleteWebhook(token, repo.getFullName(), repo.getWebhookId());
        } catch (Exception e) {
            log.warn("Could not delete webhook {} on {}: {}", repo.getWebhookId(), repo.getFullName(), e.getMessage());
        }
        repo.setWebhookId(null);
    }

    private User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
    }

    /** 32 random bytes as hex = 64 characters. */
    private String newSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}

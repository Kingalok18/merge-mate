package com.mergemate.controller;

import com.mergemate.dto.AddRepoRequest;
import com.mergemate.dto.AvailableRepoDto;
import com.mergemate.dto.RepoDto;
import com.mergemate.entity.GitRepo;
import com.mergemate.entity.IndexStatus;
import com.mergemate.exception.ApiException;
import com.mergemate.service.rag.IndexingService;
import com.mergemate.security.CurrentUser;
import com.mergemate.service.RepoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/repos")
@RequiredArgsConstructor
public class RepoController {

    private final RepoService repoService;
    private final IndexingService indexingService;

    /** Repositories connected to MergeMate. */
    @GetMapping
    public List<RepoDto> list(@AuthenticationPrincipal CurrentUser user) {
        return repoService.listMyRepos(user.id());
    }

    /** Repositories in the user's GitHub account (for the "Add repository" picker). */
    @GetMapping("/github")
    public List<AvailableRepoDto> available(@AuthenticationPrincipal CurrentUser user) {
        return repoService.listAvailable(user.id());
    }

    @PostMapping
    public ResponseEntity<RepoDto> add(@AuthenticationPrincipal CurrentUser user,
                                       @Valid @RequestBody AddRepoRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(repoService.addRepo(user.id(), request.fullName()));
    }

    @PostMapping("/{id}/webhook")
    public RepoDto reconnectWebhook(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return repoService.reconnectWebhook(user.id(), id);
    }

    /** Builds / rebuilds the knowledge base in the background; poll index-status to follow it. */
    @PostMapping("/{id}/index")
    public ResponseEntity<RepoDto> buildIndex(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        GitRepo repo = repoService.getOwnedRepo(user.id(), id);
        if (repo.getIndexStatus() == IndexStatus.INDEXING) {
            throw new ApiException(HttpStatus.CONFLICT, "The knowledge base is already being built.");
        }
        indexingService.markIndexing(id);
        indexingService.indexAsync(id);
        return ResponseEntity.accepted().body(repoService.toDto(repoService.getOwnedRepo(user.id(), id)));
    }

    /** Status, chunk count, methods, call links and when it was last built. */
    @GetMapping("/{id}/index-status")
    public RepoDto indexStatus(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return repoService.toDto(repoService.getOwnedRepo(user.id(), id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        repoService.deleteRepo(user.id(), id);
        return ResponseEntity.noContent().build();
    }
}

package com.mergemate.controller;

import com.mergemate.dto.AskRequest;
import com.mergemate.dto.AskResponse;
import com.mergemate.security.CurrentUser;
import com.mergemate.service.rag.RagChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Ask MergeMate: questions about a repository, answered with sources. */
@RestController
@RequestMapping("/api/rag/{repoId}")
@RequiredArgsConstructor
public class RagController {

    private final RagChatService ragChatService;

    @PostMapping("/ask")
    public AskResponse ask(@AuthenticationPrincipal CurrentUser user, @PathVariable Long repoId,
                           @Valid @RequestBody AskRequest request) {
        return ragChatService.ask(user.id(), repoId, request.question().trim());
    }

    @GetMapping("/history")
    public List<AskResponse> history(@AuthenticationPrincipal CurrentUser user, @PathVariable Long repoId) {
        return ragChatService.history(user.id(), repoId);
    }
}

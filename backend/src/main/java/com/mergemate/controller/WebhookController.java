package com.mergemate.controller;

import com.mergemate.service.WebhookAction;
import com.mergemate.service.WebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * GitHub calls this for every pull_request / workflow_run event.
 * Public endpoint: instead of a JWT, the X-Hub-Signature-256 header proves the call came from GitHub.
 */
@RestController
@RequestMapping("/api/webhook")
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;

    @PostMapping("/{repoId}")
    public ResponseEntity<Map<String, String>> receive(
            @PathVariable Long repoId,
            @RequestHeader(value = "X-GitHub-Event", required = false) String event,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            @RequestBody byte[] body) {   // raw bytes: the signature is computed over the exact body

        WebhookAction action = webhookService.handle(repoId, event, signature, body);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("action", action.name()));
    }
}

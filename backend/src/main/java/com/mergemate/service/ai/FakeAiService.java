package com.mergemate.service.ai;

import com.mergemate.dto.AiReviewResult;
import com.mergemate.entity.RiskLevel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Stand-in for Gemini (app.ai.fake=true): tests and demos run offline and give the same
 * result every time. Each sample PR in sample-data/prs/<name>/ can have a fake-ai.json
 * with the answer to return for that PR (matched by PR title). Other PRs get a short default answer.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.ai.fake", havingValue = "true", matchIfMissing = true)
public class FakeAiService implements AiReviewService {

    private final Map<String, AiReviewResult> cannedByTitle = new HashMap<>();
    private volatile ReviewPrompt lastPrompt;

    public FakeAiService(ObjectMapper objectMapper) throws IOException {
        var resolver = new PathMatchingResourcePatternResolver();
        for (Resource answer : resolver.getResources("classpath*:sample-data/prs/*/fake-ai.json")) {
            Resource webhook = answer.createRelative("webhook.json");
            JsonNode payload = objectMapper.readTree(webhook.getContentAsByteArray());
            String title = payload.path("pull_request").path("title").asString();
            cannedByTitle.put(title, objectMapper.readValue(answer.getContentAsByteArray(), AiReviewResult.class));
        }
        log.info("FakeAiService loaded {} canned answers", cannedByTitle.size());
    }

    @Override
    public Optional<AiReviewResult> review(ReviewPrompt prompt) {
        lastPrompt = prompt;
        AiReviewResult canned = cannedByTitle.get(prompt.title());
        if (canned != null) {
            return Optional.of(canned);
        }
        return Optional.of(new AiReviewResult(
                List.of("Updates " + prompt.title(), "No obvious problems found by the offline reviewer."),
                List.of(), RiskLevel.LOW, 8));
    }

    /** The last prompt "sent to the AI" - lets tests check that secrets were masked. */
    public ReviewPrompt getLastPrompt() {
        return lastPrompt;
    }
}

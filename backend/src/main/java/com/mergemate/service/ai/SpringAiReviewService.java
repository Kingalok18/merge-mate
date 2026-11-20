package com.mergemate.service.ai;

import com.mergemate.dto.AiReviewResult;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Real AI review with Gemini through Spring AI's ChatClient.
 * .entity(AiReviewResult.class) adds JSON-format instructions to the prompt and
 * converts the reply into our record. Bad or invalid JSON -> retry once -> give up.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.ai.fake", havingValue = "false")
public class SpringAiReviewService implements AiReviewService {

    private static final int ATTEMPTS = 2;

    private final ChatClient chatClient;
    private final Validator validator;

    public SpringAiReviewService(ChatClient reviewChatClient, Validator validator) {
        this.chatClient = reviewChatClient;
        this.validator = validator;
    }

    @Override
    public Optional<AiReviewResult> review(ReviewPrompt p) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                AiReviewResult result = chatClient.prompt()
                        .user(u -> u.text(PromptTemplates.REVIEW_USER)
                                .param("title", p.title())
                                .param("diff", p.diff())
                                .param("changedMethods", p.changedMethods())
                                .param("context", p.context()))
                        .call()
                        .entity(AiReviewResult.class);

                String problems = validate(result);
                if (problems.isEmpty()) {
                    return Optional.of(result);
                }
                log.warn("AI review attempt {} returned invalid JSON: {}", attempt, problems);
            } catch (Exception e) {
                log.warn("AI review attempt {} failed: {}", attempt, e.getMessage());
            }
        }
        return Optional.empty();
    }

    private String validate(AiReviewResult result) {
        if (result == null) return "empty reply";
        Set<ConstraintViolation<AiReviewResult>> violations = validator.validate(result);
        return violations.stream()
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .collect(Collectors.joining("; "));
    }
}

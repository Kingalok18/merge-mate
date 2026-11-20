package com.mergemate.service.ai;

import com.mergemate.dto.AiReviewResult;
import com.mergemate.dto.BuildErrorExplanation;
import com.mergemate.dto.RagAnswer;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Real AI with Gemini through Spring AI's ChatClient.
 * .entity(SomeRecord.class) adds JSON-format instructions to the prompt and converts
 * the reply into the record. Bad or invalid JSON -> retry once -> give up (empty).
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
        return callWithRetry("review", () -> chatClient.prompt()
                .user(u -> u.text(PromptTemplates.REVIEW_USER)
                        .param("title", p.title())
                        .param("diff", p.diff())
                        .param("changedMethods", p.changedMethods())
                        .param("context", p.context()))
                .call()
                .entity(AiReviewResult.class));
    }

    @Override
    public Optional<BuildErrorExplanation> explainBuild(String workflow, String job, String log) {
        return callWithRetry("build explanation", () -> chatClient.prompt()
                .system(PromptTemplates.BUILD_SYSTEM)          // replaces the default review system prompt
                .user(u -> u.text(PromptTemplates.BUILD_USER)
                        .param("workflow", workflow)
                        .param("job", job)
                        .param("log", log))
                .call()
                .entity(BuildErrorExplanation.class));
    }

    @Override
    public Optional<String> answerQuestion(String question, String context, List<ContextPiece> pieces,
                                           boolean insistOnCitations) {
        String extra = insistOnCitations
                ? "Your previous answer had no valid citations. Cite the context pieces like [1] after every fact."
                : "";
        return callWithRetry("RAG answer", () -> chatClient.prompt()
                .system(PromptTemplates.RAG_SYSTEM)
                .user(u -> u.text(PromptTemplates.RAG_USER)
                        .param("question", question)
                        .param("context", context)
                        .param("extra", extra))
                .call()
                .entity(RagAnswer.class))
                .map(RagAnswer::answer);
    }

    /** Calls the AI, validates the record, and tries once more if anything is wrong. */
    private <T> Optional<T> callWithRetry(String what, Supplier<T> call) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                T result = call.get();
                String problems = validate(result);
                if (problems.isEmpty()) {
                    return Optional.of(result);
                }
                log.warn("AI {} attempt {} returned invalid JSON: {}", what, attempt, problems);
            } catch (Exception e) {
                log.warn("AI {} attempt {} failed: {}", what, attempt, e.getMessage());
            }
        }
        return Optional.empty();
    }

    private <T> String validate(T result) {
        if (result == null) return "empty reply";
        Set<ConstraintViolation<T>> violations = validator.validate(result);
        return violations.stream()
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .collect(Collectors.joining("; "));
    }
}

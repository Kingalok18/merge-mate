package com.mergemate.service.ai;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks how Gemini's JSON reply is parsed, using a pretend model that returns fixed text. */
class SpringAiReviewServiceTest {

    /** A ChatModel that replies with the given texts, one per call. */
    static class ScriptedModel implements ChatModel {
        final Deque<String> replies;
        int calls;

        ScriptedModel(String... replies) {
            this.replies = new ArrayDeque<>(List.of(replies));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            calls++;
            return new ChatResponse(List.of(new Generation(new AssistantMessage(replies.removeFirst()))));
        }
    }

    private static final String VALID = """
            {"summary": ["Adds a feature"], "issues": [
              {"file": "src/A.java", "line": 3, "endLine": 3, "type": "BUG", "message": "NPE",
               "suggestion": "check null", "suggestedCode": null, "relatedRef": null}],
             "aiRisk": "MEDIUM", "score": 7}""";

    private final ReviewPrompt prompt = new ReviewPrompt("Title", "diff", "none", "none");

    private SpringAiReviewService serviceFor(ScriptedModel model) {
        return new SpringAiReviewService(ChatClient.builder(model).build(),
                Validation.buildDefaultValidatorFactory().getValidator());
    }

    @Test
    void validJsonBecomesARecord() {
        var model = new ScriptedModel(VALID);
        var result = serviceFor(model).review(prompt);

        assertThat(result).isPresent();
        assertThat(result.get().aiRisk()).isEqualTo(com.mergemate.entity.RiskLevel.MEDIUM);
        assertThat(result.get().issues()).singleElement().satisfies(i -> {
            assertThat(i.file()).isEqualTo("src/A.java");
            assertThat(i.line()).isEqualTo(3);
        });
        assertThat(model.calls).isEqualTo(1);
    }

    @Test
    void badJsonIsRetriedOnce() {
        var model = new ScriptedModel("this is not json", VALID);
        assertThat(serviceFor(model).review(prompt)).isPresent();
        assertThat(model.calls).isEqualTo(2);
    }

    @Test
    void invalidValuesAreRejected() {
        String badScore = VALID.replace("\"score\": 7", "\"score\": 42");
        String badType = VALID.replace("\"BUG\"", "\"OOPS\"");
        var model = new ScriptedModel(badScore, badType);
        assertThat(serviceFor(model).review(prompt)).isEmpty();
        assertThat(model.calls).isEqualTo(2);   // tried twice, then gave up
    }
}

package com.mergemate.config;

import com.mergemate.service.ai.PromptTemplates;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI setup. The ChatClient (with our system prompt) is only created when
 * app.ai.fake=false; otherwise FakeAiService is used and Gemini is never called.
 */
@Configuration
public class AiConfig {

    @Bean
    @ConditionalOnProperty(name = "app.ai.fake", havingValue = "false")
    ChatClient reviewChatClient(ChatClient.Builder builder) {
        return builder.defaultSystem(PromptTemplates.REVIEW_SYSTEM).build();
    }
}

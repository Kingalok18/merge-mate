package com.mergemate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** "app.ai.*": fake = use FakeAiService instead of calling Gemini. */
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(boolean fake) {}

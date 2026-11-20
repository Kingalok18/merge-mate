package com.mergemate.service.ai;

import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Prompts live in src/main/resources/prompts/*.st so they are easy to read and
 * to show in the report. {name} placeholders are filled by Spring AI.
 */
public final class PromptTemplates {

    public static final String REVIEW_SYSTEM = load("prompts/review-system.st");
    public static final String REVIEW_USER = load("prompts/review-user.st");
    public static final String BUILD_SYSTEM = load("prompts/build-system.st");
    public static final String BUILD_USER = load("prompts/build-user.st");
    public static final String RAG_SYSTEM = load("prompts/rag-system.st");
    public static final String RAG_USER = load("prompts/rag-user.st");

    private PromptTemplates() {}

    static String load(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing prompt file " + path, e);
        }
    }
}

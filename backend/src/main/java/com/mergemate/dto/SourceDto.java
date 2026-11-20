package com.mergemate.dto;

/**
 * One source card under an Ask MergeMate answer.
 * @param foundBy "keyword", "meaning" or "both"
 * @param url     GitHub link to the exact lines (null for reviews/build errors)
 */
public record SourceDto(
        int number,
        String type,
        String filePath,
        String className,
        String methodName,
        Integer startLine,
        Integer endLine,
        String sourceRef,
        String title,
        double score,
        String foundBy,
        String url) {}

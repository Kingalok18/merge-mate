package com.mergemate.dto;

import java.time.LocalDateTime;
import java.util.List;

/** @param found false when nothing relevant was found or the answer had no valid citation */
public record AskResponse(
        Long id,
        String question,
        String answer,
        List<SourceDto> sources,
        int citationsRemoved,
        boolean found,
        LocalDateTime createdAt) {}

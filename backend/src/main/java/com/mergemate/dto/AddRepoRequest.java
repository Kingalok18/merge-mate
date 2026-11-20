package com.mergemate.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AddRepoRequest(
        @NotBlank
        @Pattern(regexp = "[\\w.-]+/[\\w.-]+", message = "must look like owner/repository")
        String fullName) {}

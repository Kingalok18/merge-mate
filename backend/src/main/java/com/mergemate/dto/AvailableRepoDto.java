package com.mergemate.dto;

/** A repository from the user's GitHub account that they could add. */
public record AvailableRepoDto(
        String fullName,
        boolean privateRepo,
        String description,
        boolean canAdd,          // needs admin rights to create the webhook
        boolean alreadyAdded) {}

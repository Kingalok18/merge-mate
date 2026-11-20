package com.mergemate.security;

/**
 * The logged-in user, put into Spring Security's context by JwtAuthFilter.
 * Controllers get it with {@code @AuthenticationPrincipal CurrentUser user}.
 */
public record CurrentUser(Long id, String login) {}

package com.mergemate.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A MergeMate user. Users sign in with GitHub, so there is no password:
 * we store their GitHub id/profile and their (encrypted) GitHub access token.
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** GitHub's numeric user id (never changes, unlike the login name). */
    @Column(nullable = false, unique = true)
    private Long githubId;

    /** GitHub username, e.g. "octocat". */
    @Column(nullable = false, length = 100)
    private String login;

    @Column(length = 200)
    private String name;

    @Column(length = 200)
    private String email;

    @Column(length = 500)
    private String avatarUrl;

    /** GitHub access token, AES-GCM encrypted (see TokenCipher). */
    @Column(columnDefinition = "TEXT")
    private String githubTokenEnc;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime lastLoginAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

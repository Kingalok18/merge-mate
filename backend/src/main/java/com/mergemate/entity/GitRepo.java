package com.mergemate.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A GitHub repository that a user connected to MergeMate.
 * GitHub sends this repo's events to /api/webhook/{id}, signed with webhookSecret.
 */
@Entity
@Table(name = "repositories",
       uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "full_name"}))
@Getter
@Setter
@NoArgsConstructor
public class GitRepo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    /** "owner/name", e.g. "octocat/hello-world". */
    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(nullable = false, length = 100)
    private String defaultBranch;

    private boolean privateRepo;

    @Column(nullable = false, length = 64)
    private String webhookSecret;

    /** Id of the webhook MergeMate created on GitHub (null if not created yet). */
    private Long webhookId;

    /** Why creating the webhook failed, shown on the Repositories page. */
    @Column(length = 500)
    private String webhookError;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IndexStatus indexStatus = IndexStatus.NOT_INDEXED;

    private LocalDateTime lastIndexedAt;

    @Column(length = 40)
    private String lastIndexedSha;

    private int chunkCount;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Removing a repository also removes its reviews. */
    @OneToMany(mappedBy = "repo", cascade = CascadeType.REMOVE)
    private List<Review> reviews = new ArrayList<>();

    @OneToMany(mappedBy = "repo", cascade = CascadeType.REMOVE)
    private List<BuildError> buildErrors = new ArrayList<>();

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

package com.mergemate.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * One MergeMate review of one commit of a pull request.
 * A new push to the PR = new commit SHA = new Review row (the GitHub comment is updated).
 */
@Entity
@Table(name = "reviews",
       uniqueConstraints = @UniqueConstraint(columnNames = {"repo_id", "pr_number", "commit_sha"}))
@Getter
@Setter
@NoArgsConstructor
public class Review {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private GitRepo repo;

    @Column(name = "pr_number", nullable = false)
    private int prNumber;

    @Column(length = 300)
    private String prTitle;

    @Column(length = 100)
    private String author;

    @Column(name = "commit_sha", nullable = false, length = 40)
    private String commitSha;

    /** AI summary points, one per line. */
    @Column(columnDefinition = "TEXT")
    private String summary;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private RiskLevel riskLevel;

    /** 1-10 from the AI; null if the AI review was not available. */
    private Integer score;

    private int linesAdded;
    private int linesRemoved;
    private int filesChanged;
    private int changedMethods;
    private int contextChunksUsed;
    private int breakingChanges;
    private int findingsBlocked;
    private int suggestionsPosted;

    /** The related code pieces given to the AI, one per line ("C1 CheckoutController.preview (...)"). */
    @Column(columnDefinition = "TEXT")
    private String contextSources;

    /** false when Gemini failed and only rule-based results were posted. */
    private boolean aiAvailable;

    @Column(length = 500)
    private String commentUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ReviewStatus status;

    @Column(length = 500)
    private String errorMessage;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "review", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ReviewIssue> issues = new ArrayList<>();

    @OneToMany(mappedBy = "review", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SecurityAlert> alerts = new ArrayList<>();

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public void addIssue(ReviewIssue issue) {
        issue.setReview(this);
        issues.add(issue);
    }

    public void addAlert(SecurityAlert alert) {
        alert.setReview(this);
        alerts.add(alert);
    }
}

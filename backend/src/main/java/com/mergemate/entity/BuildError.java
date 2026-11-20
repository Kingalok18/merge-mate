package com.mergemate.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** A failed GitHub Actions run, explained in simple English. */
@Entity
@Table(name = "build_errors")
@Getter
@Setter
@NoArgsConstructor
public class BuildError {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private GitRepo repo;

    /** Null when the run doesn't belong to a pull request (e.g. a push to main). */
    private Integer prNumber;

    /** GitHub's workflow run id - unique, so the same run is never explained twice. */
    @Column(nullable = false, unique = true)
    private Long runId;

    @Column(length = 200)
    private String workflowName;

    @Column(length = 200)
    private String jobName;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private BuildErrorType errorType;

    /** What failed + why, in simple English. */
    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(columnDefinition = "TEXT")
    private String fix;

    @Column(length = 500)
    private String runUrl;

    @Column(length = 500)
    private String commentUrl;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

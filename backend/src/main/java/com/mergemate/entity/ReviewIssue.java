package com.mergemate.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One finding of a review (from a rule or from the AI). */
@Entity
@Table(name = "review_issues")
@Getter
@Setter
@NoArgsConstructor
public class ReviewIssue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id")
    private Review review;

    @Column(nullable = false, length = 500)
    private String fileName;

    /** Null = applies to the file in general (shown in the summary, not inline). */
    private Integer lineNumber;
    private Integer endLine;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IssueType issueType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private IssueSource source;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(columnDefinition = "TEXT")
    private String suggestionText;

    /** Replacement code for lineNumber..endLine (GitHub "suggested change"). */
    @Column(columnDefinition = "TEXT")
    private String suggestedCode;

    private boolean postedInline;

    /** For breaking changes: where the affected caller is. */
    @Column(length = 500)
    private String relatedFile;
    private Integer relatedLine;
}

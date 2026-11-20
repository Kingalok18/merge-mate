package com.mergemate.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One row of the call map: "callerClass.callerMethod (in callerFile, line callLine)
 * calls calledMethod with argCount arguments". Built from the default branch.
 */
@Entity
@Table(name = "code_references",
       indexes = @Index(name = "idx_ref_called", columnList = "repo_id, called_method"))
@Getter
@Setter
@NoArgsConstructor
public class CodeReference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "repo_id", nullable = false)
    private Long repoId;

    @Column(nullable = false, length = 500)
    private String callerFile;

    @Column(length = 200)
    private String callerClass;

    @Column(length = 200)
    private String callerMethod;

    private int callLine;

    @Column(name = "called_method", nullable = false, length = 200)
    private String calledMethod;

    private int argCount;

    @Column(length = 500)
    private String callText;
}

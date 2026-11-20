package com.mergemate.service.guard;

import com.mergemate.dto.AiIssue;
import com.mergemate.entity.IssueType;
import com.mergemate.service.code.DiffParser;
import com.mergemate.service.code.DiffParser.FileDiff;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GroundingGuardTest {

    private final GroundingGuard guard = new GroundingGuard();

    // UserService.java: lines 10 and 11 were added
    private final Map<String, FileDiff> pr = Map.of("src/UserService.java", DiffParser.parse(
            "src/UserService.java", "modified",
            "@@ -9,2 +9,4 @@\n context9\n+    User u = repo.findById(id).get();\n+    return u;\n context12"));

    private AiIssue issue(String file, Integer line, Integer end, String type, String code, String ref) {
        return new AiIssue(file, line, end, IssueType.valueOf(type), "msg", "fix it", code, ref);
    }

    @Test
    void findingOnChangedLineIsKept() {
        var r = guard.checkReview(List.of(issue("src/UserService.java", 10, 10, "BUG", "    User u = repo.findById(id).orElseThrow();", null)), pr, Set.of());
        assertThat(r.blocked()).isZero();
        assertThat(r.kept()).singleElement().satisfies(i -> {
            assertThat(i.line()).isEqualTo(10);
            assertThat(i.suggestedCode()).contains("orElseThrow");
        });
    }

    @Test
    void fileNotInPrIsBlocked() {
        var r = guard.checkReview(List.of(issue("src/Imaginary.java", 3, 3, "BUG", null, null)), pr, Set.of());
        assertThat(r.blocked()).isEqualTo(1);
        assertThat(r.kept()).isEmpty();
    }

    @Test
    void unchangedLineMovesFindingToSummaryOnly() {
        var r = guard.checkReview(List.of(issue("src/UserService.java", 9, 9, "STYLE", "x", null)), pr, Set.of());
        assertThat(r.movedToSummary()).isEqualTo(1);
        assertThat(r.kept()).singleElement().satisfies(i -> {
            assertThat(i.line()).isNull();
            assertThat(i.suggestedCode()).isNull();   // no inline suggestion without a valid line
        });
    }

    @Test
    void rangeMustBeFullyChanged() {
        var r = guard.checkReview(List.of(issue("src/UserService.java", 10, 12, "BUG", null, null)), pr, Set.of());
        assertThat(r.kept().getFirst().line()).isNull();   // line 12 is a context line
    }

    @Test
    void suggestionIdenticalToCurrentCodeIsDropped() {
        var r = guard.checkReview(List.of(issue("src/UserService.java", 11, 11, "STYLE", "  return   u;", null)), pr, Set.of());
        assertThat(r.kept().getFirst().suggestedCode()).isNull();
        assertThat(r.kept().getFirst().line()).isEqualTo(11);
    }

    @Test
    void duplicatesAreRemoved() {
        var a = issue("src/UserService.java", 10, 10, "BUG", null, null);
        var r = guard.checkReview(List.of(a, a), pr, Set.of());
        assertThat(r.kept()).hasSize(1);
    }

    @Test
    void citationsMustPointAtRealSources() {
        var check = guard.checkCitations("Login is in AuthService [1] and AuthController [2], also see [7].", 5);
        assertThat(check.validCitations()).containsExactly(1, 2);
        assertThat(check.removed()).isEqualTo(1);
        assertThat(check.answer()).isEqualTo("Login is in AuthService [1] and AuthController [2], also see.");
    }

    @Test
    void citationListsAreSplitAndChecked() {
        var check = guard.checkCitations("Handled in AuthService [1, 3, 9].", 5);
        assertThat(check.validCitations()).containsExactly(1, 3);
        assertThat(check.removed()).isEqualTo(1);
        assertThat(check.answer()).isEqualTo("Handled in AuthService [1][3].");
    }

    @Test
    void answerWithoutCitationsHasNoValidOnes() {
        var check = guard.checkCitations("It is somewhere in the code.", 5);
        assertThat(check.validCitations()).isEmpty();
        assertThat(check.removed()).isZero();
    }

    @Test
    void breakingChangeInAFileThatWasGivenAsContextIsKept() {
        // seen live: Gemini reported the forgotten caller in CheckoutController.java without a [C] label
        var atCaller = issue("src/CheckoutController.java", 49, 49, "BREAKING_CHANGE", "x", null);
        var elsewhere = issue("src/Unrelated.java", 3, 3, "BREAKING_CHANGE", null, null);
        var notBreaking = issue("src/CheckoutController.java", 49, 49, "BUG", null, null);

        var r = guard.checkReview(List.of(atCaller, elsewhere, notBreaking), pr, Set.of("C1"),
                Set.of("src/CheckoutController.java"));

        assertThat(r.kept()).singleElement().satisfies(i -> {
            assertThat(i.file()).isEqualTo("src/CheckoutController.java");
            assertThat(i.line()).isEqualTo(49);                 // the caller's line is kept
            assertThat(i.suggestedCode()).isNull();             // no inline fix outside the PR
        });
        assertThat(r.blocked()).isEqualTo(2);                   // unknown file, and a non-breaking finding
        assertThat(r.movedToSummary()).isZero();
    }

    @Test
    void breakingChangeInOtherFileNeedsARealContextRef() {
        var grounded = issue("src/CheckoutController.java", null, null, "BREAKING_CHANGE", null, "C2");
        var invented = issue("src/CheckoutController.java", null, null, "BREAKING_CHANGE", null, "C9");
        var r = guard.checkReview(List.of(grounded, invented), pr, Set.of("C1", "C2"));
        assertThat(r.kept()).containsExactly(grounded);
        assertThat(r.blocked()).isEqualTo(1);
    }
}

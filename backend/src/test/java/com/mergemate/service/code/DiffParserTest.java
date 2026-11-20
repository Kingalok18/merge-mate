package com.mergemate.service.code;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiffParserTest {

    @Test
    void addedLinesGetNewSideLineNumbers() {
        String patch = """
                @@ -15,6 +15,7 @@ public class PriceCalculator {
                 public class PriceCalculator {

                     private static final BigDecimal TAX_RATE = new BigDecimal("0.18");
                +    private static final BigDecimal FREE = new BigDecimal("499.00");

                     public BigDecimal calculateSubtotal(Cart cart) {
                         BigDecimal subtotal = BigDecimal.ZERO;""";
        var diff = DiffParser.parse("PriceCalculator.java", "modified", patch);

        assertThat(diff.addedLines()).containsOnlyKeys(18);
        assertThat(diff.addedLines().get(18)).contains("FREE");
        assertThat(diff.linesAdded()).isEqualTo(1);
        assertThat(diff.linesRemoved()).isZero();
        assertThat(diff.hunks()).hasSize(1);
    }

    @Test
    void multipleHunksAndRemovedLines() {
        String patch = """
                @@ -1,3 +1,3 @@
                 line one
                -old two
                +new two
                 line three
                @@ -10,2 +10,4 @@ class X {
                 ten
                +eleven
                +twelve
                 thirteen""";
        var diff = DiffParser.parse("X.java", "modified", patch);

        assertThat(diff.addedLines()).containsOnlyKeys(2, 11, 12);
        assertThat(diff.linesRemoved()).isEqualTo(1);
        assertThat(diff.hunks()).extracting(DiffParser.Hunk::newStart).containsExactly(1, 10);
        assertThat(diff.isAddedLine(10)).isFalse();   // context line, not changed
    }

    @Test
    void deletedFileHasNoAddedLines() {
        String patch = """
                @@ -1,3 +0,0 @@
                -a
                -b
                -c""";
        var diff = DiffParser.parse("Old.java", "removed", patch);
        assertThat(diff.addedLines()).isEmpty();
        assertThat(diff.linesRemoved()).isEqualTo(3);
    }

    @Test
    void newFileAndNoNewlineMarker() {
        String patch = """
                @@ -0,0 +1,2 @@
                +first
                +second
                \\ No newline at end of file""";
        var diff = DiffParser.parse("New.java", "added", patch);
        assertThat(diff.addedLines()).containsOnlyKeys(1, 2);
    }

    @Test
    void hunkHeaderWithoutCounts() {
        var diff = DiffParser.parse("A.txt", "modified", "@@ -5 +5 @@\n-x\n+y");
        assertThat(diff.addedLines()).containsOnlyKeys(5);
        assertThat(diff.hunks().getFirst().newCount()).isEqualTo(1);
    }

    @Test
    void nullPatchForBinaryFiles() {
        var diff = DiffParser.parse("logo.png", "added", null);
        assertThat(diff.addedLines()).isEmpty();
        assertThat(diff.patch()).isEmpty();
    }

    @Test
    void lineNumbersAreShownForTheAi() {
        String numbered = DiffParser.withLineNumbers("@@ -1,2 +1,2 @@\n keep\n-old\n+new");
        assertThat(numbered).contains("    1  keep").contains("      -old").contains("    2 +new");
    }

    @Test
    void splitsGitDiffIntoFiles() {
        String gitDiff = """
                diff --git a/src/A.java b/src/A.java
                --- a/src/A.java
                +++ b/src/A.java
                @@ -1 +1 @@
                -a
                +b
                diff --git a/src/New.java b/src/New.java
                --- /dev/null
                +++ b/src/New.java
                @@ -0,0 +1 @@
                +hello
                diff --git a/src/Gone.java b/src/Gone.java
                --- a/src/Gone.java
                +++ /dev/null
                @@ -1 +0,0 @@
                -bye
                """;
        var files = DiffParser.splitGitDiff(gitDiff);
        assertThat(files).extracting(DiffParser.RawFilePatch::path)
                .containsExactly("src/A.java", "src/New.java", "src/Gone.java");
        assertThat(files).extracting(DiffParser.RawFilePatch::status)
                .containsExactly("modified", "added", "removed");
        assertThat(files.get(1).patch()).startsWith("@@ -0,0 +1 @@");
    }
}

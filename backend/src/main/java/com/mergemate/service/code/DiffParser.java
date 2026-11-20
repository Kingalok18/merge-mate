package com.mergemate.service.code;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a unified diff (the "patch" GitHub gives for each changed file).
 *
 * Example hunk:
 *   @@ -15,6 +15,7 @@ public class PriceCalculator {
 *    unchanged line          (old line 15, new line 15)
 *   -removed line            (old side only)
 *   +added line              (new side only -> recorded in addedLines)
 *
 * We need the line numbers on the NEW side of every added line because GitHub
 * only lets us comment on (and suggest changes to) lines that are part of the diff.
 */
public final class DiffParser {

    private static final Pattern HUNK_HEADER =
            Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@.*");

    private DiffParser() {}

    public record Hunk(int oldStart, int oldCount, int newStart, int newCount) {
        public int newEnd() {
            return newStart + Math.max(newCount, 1) - 1;
        }
    }

    /**
     * One changed file.
     * @param addedLines new-side line number -> text of the added line (without the "+")
     */
    public record FileDiff(String path, String status, SortedMap<Integer, String> addedLines,
                           List<Hunk> hunks, int linesAdded, int linesRemoved, String patch) {

        public boolean isAddedLine(int line) {
            return addedLines.containsKey(line);
        }
    }

    /** Parses one file's patch. status is GitHub's: added, modified, removed, renamed. */
    public static FileDiff parse(String path, String status, String patch) {
        SortedMap<Integer, String> added = new TreeMap<>();
        List<Hunk> hunks = new ArrayList<>();
        int removed = 0;
        int newLine = 0;

        if (patch != null) {
            for (String line : patch.split("\n", -1)) {
                Matcher m = HUNK_HEADER.matcher(line);
                if (m.matches()) {
                    Hunk h = new Hunk(Integer.parseInt(m.group(1)), count(m.group(2)),
                            Integer.parseInt(m.group(3)), count(m.group(4)));
                    hunks.add(h);
                    newLine = h.newStart();
                } else if (hunks.isEmpty() || line.startsWith("\\")) {
                    // header lines before the first hunk, or "\ No newline at end of file"
                } else if (line.startsWith("+")) {
                    added.put(newLine++, line.substring(1));
                } else if (line.startsWith("-")) {
                    removed++;
                } else if (line.startsWith(" ") || line.isEmpty()) {
                    newLine++;   // context line: exists on both sides
                }
            }
        }
        return new FileDiff(path, status, added, hunks, added.size(), removed, patch == null ? "" : patch);
    }

    /**
     * The patch with the new-file line number in front of every added and unchanged line,
     * so the AI can point at exact lines instead of counting from the @@ headers:
     *     18 +    private static final BigDecimal FREE_SHIPPING_FROM = ...
     *     19          (unchanged line)
     *        -    (removed line, no new line number)
     */
    public static String withLineNumbers(String patch) {
        if (patch == null) return "";
        StringBuilder out = new StringBuilder();
        int newLine = 0;
        for (String line : patch.split("\n", -1)) {
            Matcher m = HUNK_HEADER.matcher(line);
            if (m.matches()) {
                newLine = Integer.parseInt(m.group(3));
                out.append(line).append('\n');
            } else if (line.startsWith("+")) {
                out.append(String.format("%5d +", newLine++)).append(line.substring(1)).append('\n');
            } else if (line.startsWith("-")) {
                out.append("      -").append(line.substring(1)).append('\n');
            } else if (line.startsWith("\\")) {
                // skip "\ No newline at end of file"
            } else if (line.startsWith(" ")) {
                out.append(String.format("%5d  ", newLine++)).append(line.substring(1)).append('\n');
            }
        }
        return out.toString();
    }

    /** "@@ -5 +5 @@" means a count of 1 when the number is left out. */
    private static int count(String group) {
        return group == null ? 1 : Integer.parseInt(group);
    }

    /** A file taken out of a multi-file "git diff" output. */
    public record RawFilePatch(String path, String status, String patch) {}

    /**
     * Splits the output of "git diff" (many files) into one patch per file,
     * in the same shape GitHub's PR files API returns. Used for the sample fixtures.
     */
    public static List<RawFilePatch> splitGitDiff(String fullDiff) {
        List<RawFilePatch> result = new ArrayList<>();
        String[] sections = fullDiff.split("(?m)^(?=diff --git )");
        for (String section : sections) {
            if (!section.startsWith("diff --git ")) continue;
            String oldPath = null, newPath = null;
            StringBuilder patch = new StringBuilder();
            boolean inHunks = false;
            for (String line : section.split("\n", -1)) {
                if (!inHunks && line.startsWith("--- ")) oldPath = stripPrefix(line.substring(4));
                else if (!inHunks && line.startsWith("+++ ")) newPath = stripPrefix(line.substring(4));
                else if (line.startsWith("@@")) inHunks = true;
                if (inHunks) patch.append(line).append('\n');
            }
            String status = oldPath == null ? "added" : newPath == null ? "removed" : "modified";
            String path = newPath != null ? newPath : oldPath;
            result.add(new RawFilePatch(path, status, patch.toString().stripTrailing()));
        }
        return result;
    }

    /** "a/src/X.java" -> "src/X.java"; "/dev/null" -> null */
    private static String stripPrefix(String p) {
        p = p.trim();
        if (p.equals("/dev/null")) return null;
        return (p.startsWith("a/") || p.startsWith("b/")) ? p.substring(2) : p;
    }
}

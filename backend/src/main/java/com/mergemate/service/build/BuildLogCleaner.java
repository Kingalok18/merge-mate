package com.mergemate.service.build;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Makes a raw GitHub Actions log short and readable before it goes to the AI:
 * removes colour codes and timestamps, then keeps only the last N lines
 * (the error is almost always at the end).
 */
public final class BuildLogCleaner {

    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;]*[A-Za-z]");
    private static final Pattern TIMESTAMP = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z ?");

    private BuildLogCleaner() {}

    public static String lastLines(String rawLog, int maxLines) {
        if (rawLog == null) return "";
        List<String> lines = rawLog.lines()
                .map(l -> ANSI.matcher(l).replaceAll(""))
                .map(l -> TIMESTAMP.matcher(l).replaceFirst(""))
                .map(String::stripTrailing)
                .filter(l -> !l.isBlank())
                .filter(l -> !l.startsWith("##[group]") && !l.startsWith("##[endgroup]"))
                .toList();
        return String.join("\n", lines.subList(Math.max(0, lines.size() - maxLines), lines.size()));
    }
}

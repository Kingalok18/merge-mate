package com.mergemate.service.code;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits code names into words so keyword search can find them:
 *   getUserById -> "get user by id",  HTTPServer -> "http server",  MAX_RETRY_COUNT -> "max retry count"
 * MySQL FULLTEXT sees "getUserById" as one word, so a search for "user" would miss it without this.
 */
public final class IdentifierSplitter {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    // a word boundary inside camelCase: aB, or ABc (end of an acronym)
    private static final Pattern CAMEL = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");

    private IdentifierSplitter() {}

    /** "getUserById" -> ["get", "user", "by", "id"] */
    public static List<String> words(String identifier) {
        List<String> words = new ArrayList<>();
        for (String part : identifier.split("_+")) {
            for (String w : CAMEL.split(part)) {
                if (!w.isEmpty()) words.add(w.toLowerCase(Locale.ROOT));
            }
        }
        return words;
    }

    public static String split(String identifier) {
        return String.join(" ", words(identifier));
    }

    /**
     * The text plus the split form of every compound identifier in it, lowercased.
     * Used for the FULLTEXT search_text column and for search queries.
     */
    public static String expand(String text) {
        StringBuilder extra = new StringBuilder();
        Matcher m = IDENTIFIER.matcher(text);
        while (m.find()) {
            List<String> w = words(m.group());
            if (w.size() > 1) extra.append(' ').append(String.join(" ", w));
        }
        return (text + extra).toLowerCase(Locale.ROOT);
    }
}

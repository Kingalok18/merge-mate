package com.mergemate.service.security;

import com.mergemate.entity.AlertType;
import com.mergemate.service.code.DiffParser.FileDiff;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds secrets in a pull request and masks them before any text is sent to the AI.
 * Only ADDED lines are scanned: a secret that was already in the code is not this PR's fault.
 */
@Service
public class SecurityCheckService {

    public static final String MASK = "****MASKED****";

    private static final Pattern AWS_KEY = Pattern.compile("AKIA[0-9A-Z]{16}");
    private static final Pattern GITHUB_TOKEN = Pattern.compile("ghp_[A-Za-z0-9]{36}");
    private static final Pattern PRIVATE_KEY = Pattern.compile("-----BEGIN (RSA |EC )?PRIVATE KEY-----");
    private static final Pattern PASSWORD = Pattern.compile("(?i)password\\s*=\\s*[\"'].+[\"']");

    private static final Map<AlertType, Pattern> LINE_RULES = Map.of(
            AlertType.AWS_KEY, AWS_KEY,
            AlertType.GITHUB_TOKEN, GITHUB_TOKEN,
            AlertType.PRIVATE_KEY, PRIVATE_KEY,
            AlertType.PASSWORD, PASSWORD);

    // Masking patterns (a bit wider than detection, so the secret value itself is hidden)
    private static final Pattern PRIVATE_KEY_BLOCK = Pattern.compile(
            "-----BEGIN (RSA |EC )?PRIVATE KEY-----[\\s\\S]*?(-----END (RSA |EC )?PRIVATE KEY-----|\\z)");
    private static final Pattern PASSWORD_VALUE =
            Pattern.compile("(?i)(password\\s*=\\s*)([\"'])[^\"'\\n]+([\"'])");
    private static final Pattern ENV_VALUE =
            Pattern.compile("(?m)^([+\\- ]?\\s*[A-Za-z_][A-Za-z0-9_.]*\\s*=).*$");

    public record Finding(String file, Integer line, AlertType type) {}

    public List<Finding> scan(List<FileDiff> files) {
        List<Finding> findings = new ArrayList<>();
        for (FileDiff file : files) {
            if (isEnvFile(file.path()) && "added".equals(file.status())) {
                findings.add(new Finding(file.path(), null, AlertType.ENV_FILE));
            }
            for (var line : file.addedLines().entrySet()) {
                for (var rule : LINE_RULES.entrySet()) {
                    if (rule.getValue().matcher(line.getValue()).find()) {
                        findings.add(new Finding(file.path(), line.getKey(), rule.getKey()));
                    }
                }
            }
        }
        // stable order for comments and tests: by file, then line
        findings.sort((a, b) -> a.file().equals(b.file())
                ? Integer.compare(a.line() == null ? 0 : a.line(), b.line() == null ? 0 : b.line())
                : a.file().compareTo(b.file()));
        return findings;
    }

    /** Replaces every secret in the text with ****MASKED****. */
    public String mask(String text) {
        if (text == null) return null;
        String out = PRIVATE_KEY_BLOCK.matcher(text).replaceAll(Matcher.quoteReplacement(MASK));
        out = AWS_KEY.matcher(out).replaceAll(MASK);
        out = GITHUB_TOKEN.matcher(out).replaceAll(MASK);
        out = PASSWORD_VALUE.matcher(out).replaceAll("$1$2" + Matcher.quoteReplacement(MASK) + "$3");
        return out;
    }

    /** Like mask(), but for .env files every value is hidden (any of them may be a secret). */
    public String maskFile(String path, String text) {
        String out = mask(text);
        return isEnvFile(path) && out != null
                ? ENV_VALUE.matcher(out).replaceAll("$1" + Matcher.quoteReplacement(MASK))
                : out;
    }

    static boolean isEnvFile(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.equals(".env") || name.startsWith(".env.");
    }
}

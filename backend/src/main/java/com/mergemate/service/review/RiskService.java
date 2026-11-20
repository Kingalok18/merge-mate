package com.mergemate.service.review;

import com.mergemate.entity.RiskLevel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Combines simple rules with the AI's opinion into one risk level.
 *   HIGH:   any secret, any breaking change, AI says HIGH, or more than 500 lines changed
 *   MEDIUM: AI says MEDIUM, more than 200 lines changed, or code changed without any test change
 *   LOW:    everything else
 */
@Service
public class RiskService {

    public record Input(int securityAlerts, int breakingChanges, String aiRisk,
                        int linesChanged, boolean codeChanged, boolean testsChanged) {}

    public record Result(RiskLevel level, List<String> reasons) {}

    public Result assess(Input in) {
        List<String> high = new ArrayList<>();
        if (in.securityAlerts() > 0) high.add(in.securityAlerts() + " secret(s) found");
        if (in.breakingChanges() > 0) high.add(in.breakingChanges() + " possible breaking change(s)");
        if ("HIGH".equals(in.aiRisk())) high.add("AI rated the change HIGH risk");
        if (in.linesChanged() > 500) high.add(in.linesChanged() + " lines changed (> 500)");
        if (!high.isEmpty()) return new Result(RiskLevel.HIGH, high);

        List<String> medium = new ArrayList<>();
        if ("MEDIUM".equals(in.aiRisk())) medium.add("AI rated the change MEDIUM risk");
        if (in.linesChanged() > 200) medium.add(in.linesChanged() + " lines changed (> 200)");
        if (in.codeChanged() && !in.testsChanged()) medium.add("code changed but no tests were changed");
        if (!medium.isEmpty()) return new Result(RiskLevel.MEDIUM, medium);

        return new Result(RiskLevel.LOW, List.of());
    }

    private static final List<String> CODE_EXTENSIONS = List.of(
            ".java", ".kt", ".py", ".js", ".jsx", ".ts", ".tsx", ".go", ".cs", ".rb", ".php", ".sql");

    public static boolean isCodeFile(String path) {
        return CODE_EXTENSIONS.stream().anyMatch(path::endsWith);
    }

    /** src/test/..., *Test.java, *.test.js, *_test.py, __tests__/ ... */
    public static boolean isTestFile(String path) {
        String p = path.toLowerCase();
        String name = p.substring(p.lastIndexOf('/') + 1);
        return p.contains("/test/") || p.startsWith("test/") || p.contains("/tests/") || p.contains("__tests__/")
                || name.matches(".*(test|tests|spec)\\.[a-z]+") || name.matches("test_.*\\.py")
                || name.contains(".test.") || name.contains(".spec.") || name.contains("_test.");
    }
}

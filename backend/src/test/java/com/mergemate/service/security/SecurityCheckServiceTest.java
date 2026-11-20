package com.mergemate.service.security;

import com.mergemate.entity.AlertType;
import com.mergemate.service.code.DiffParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityCheckServiceTest {

    private final SecurityCheckService service = new SecurityCheckService();

    // Fake secrets, built at runtime so this file itself doesn't trip secret scanners
    private static final String AWS = "AKIA" + "IOSFODNN7EXAMPLE";
    private static final String GH = "ghp_" + "a".repeat(36);

    private List<SecurityCheckService.Finding> scanAdded(String path, String... lines) {
        StringBuilder patch = new StringBuilder("@@ -0,0 +1," + lines.length + " @@\n");
        for (String l : lines) patch.append('+').append(l).append('\n');
        return service.scan(List.of(DiffParser.parse(path, "added", patch.toString())));
    }

    @Test
    void findsEachKindOfSecretWithItsLine() {
        var findings = scanAdded("Config.java",
                "String key = \"" + AWS + "\";",
                "String token = \"" + GH + "\";",
                "-----BEGIN RSA PRIVATE KEY-----",
                "String password = \"hunter2\";",
                "int answer = 42;");
        assertThat(findings).extracting(SecurityCheckService.Finding::type)
                .containsExactly(AlertType.AWS_KEY, AlertType.GITHUB_TOKEN, AlertType.PRIVATE_KEY, AlertType.PASSWORD);
        assertThat(findings).extracting(SecurityCheckService.Finding::line).containsExactly(1, 2, 3, 4);
    }

    @Test
    void newEnvFileIsReported() {
        var findings = scanAdded("backend/.env", "DB_URL=jdbc:mysql://x");
        assertThat(findings).extracting(SecurityCheckService.Finding::type).containsExactly(AlertType.ENV_FILE);
    }

    @Test
    void onlyAddedLinesAreScanned() {
        String patch = "@@ -1,2 +1,1 @@\n-String key = \"" + AWS + "\";\n int x = 1;";
        var findings = service.scan(List.of(DiffParser.parse("A.java", "modified", patch)));
        assertThat(findings).isEmpty();   // the key was REMOVED - that's good, not an alert
    }

    @Test
    void cleanCodeHasNoFindings() {
        assertThat(scanAdded("A.java", "String passwordHint = getHint();", "int AKIA = 3;")).isEmpty();
    }

    @Test
    void maskHidesEverySecretButKeepsTheRest() {
        String text = "key=" + AWS + "\ntoken " + GH + "\nString password = \"hunter2\";\nint x = 1;";
        String masked = service.mask(text);
        assertThat(masked).doesNotContain(AWS).doesNotContain(GH).doesNotContain("hunter2")
                .contains("password = \"****MASKED****\"")
                .contains("int x = 1;");
    }

    @Test
    void maskHidesWholePrivateKeyBlock() {
        String text = "-----BEGIN PRIVATE KEY-----\nMIIEvQIBADANBg\nabc123\n-----END PRIVATE KEY-----\nafter";
        String masked = service.mask(text);
        assertThat(masked).doesNotContain("MIIEvQIBADANBg").doesNotContain("abc123").endsWith("after");
    }

    @Test
    void envFileValuesAreAllMasked() {
        String masked = service.maskFile(".env", "+DB_PASSWORD=supersecret\n+API_URL=https://x");
        assertThat(masked).doesNotContain("supersecret").doesNotContain("https://x").contains("+DB_PASSWORD=****MASKED****");
    }
}

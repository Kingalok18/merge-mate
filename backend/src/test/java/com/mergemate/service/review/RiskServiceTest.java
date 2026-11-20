package com.mergemate.service.review;

import com.mergemate.entity.RiskLevel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RiskServiceTest {

    private final RiskService risk = new RiskService();

    private RiskLevel level(int alerts, int breaking, String ai, int lines, boolean code, boolean tests) {
        return risk.assess(new RiskService.Input(alerts, breaking, ai, lines, code, tests)).level();
    }

    @Test
    void highRules() {
        assertThat(level(1, 0, "LOW", 5, true, true)).isEqualTo(RiskLevel.HIGH);    // secret
        assertThat(level(0, 1, "LOW", 5, true, true)).isEqualTo(RiskLevel.HIGH);    // breaking change
        assertThat(level(0, 0, "HIGH", 5, true, true)).isEqualTo(RiskLevel.HIGH);   // AI says so
        assertThat(level(0, 0, "LOW", 501, true, true)).isEqualTo(RiskLevel.HIGH);  // huge PR
    }

    @Test
    void mediumRules() {
        assertThat(level(0, 0, "MEDIUM", 5, true, true)).isEqualTo(RiskLevel.MEDIUM);
        assertThat(level(0, 0, "LOW", 201, true, true)).isEqualTo(RiskLevel.MEDIUM);
        assertThat(level(0, 0, "LOW", 5, true, false)).isEqualTo(RiskLevel.MEDIUM);  // no tests
    }

    @Test
    void lowWhenNothingApplies() {
        assertThat(level(0, 0, "LOW", 5, true, true)).isEqualTo(RiskLevel.LOW);
        assertThat(level(0, 0, null, 5, false, false)).isEqualTo(RiskLevel.LOW);   // docs only, AI down
    }

    @Test
    void reasonsExplainTheLevel() {
        var result = risk.assess(new RiskService.Input(2, 0, "LOW", 5, true, true));
        assertThat(result.reasons()).containsExactly("2 secret(s) found");
    }

    @Test
    void recognisesTestAndCodeFiles() {
        assertThat(RiskService.isTestFile("src/test/java/a/FooTest.java")).isTrue();
        assertThat(RiskService.isTestFile("web/src/App.test.jsx")).isTrue();
        assertThat(RiskService.isTestFile("tests/test_api.py")).isTrue();
        assertThat(RiskService.isTestFile("src/main/java/a/Foo.java")).isFalse();
        assertThat(RiskService.isCodeFile("README.md")).isFalse();
        assertThat(RiskService.isCodeFile("src/main/java/a/Foo.java")).isTrue();
    }
}

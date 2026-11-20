package com.mergemate.service.build;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BuildLogCleanerTest {

    @Test
    void removesColoursTimestampsAndGroupMarkers() {
        String raw = """
                2026-11-18T10:10:00.1234567Z ##[group]Run mvn -B verify
                2026-11-18T10:10:01.1234567Z [\u001B[1;31mERROR\u001B[m] Tests run: 3, Failures: 1
                2026-11-18T10:10:02.1234567Z ##[endgroup]

                2026-11-18T10:10:03.1234567Z BUILD FAILURE""";
        assertThat(BuildLogCleaner.lastLines(raw, 100))
                .isEqualTo("[ERROR] Tests run: 3, Failures: 1\nBUILD FAILURE");
    }

    @Test
    void keepsOnlyTheLastLines() {
        StringBuilder raw = new StringBuilder();
        for (int i = 1; i <= 250; i++) raw.append("line ").append(i).append('\n');
        String clean = BuildLogCleaner.lastLines(raw.toString(), 100);
        assertThat(clean.lines()).hasSize(100);
        assertThat(clean).startsWith("line 151").endsWith("line 250");
    }

    @Test
    void nullLogGivesEmptyText() {
        assertThat(BuildLogCleaner.lastLines(null, 100)).isEmpty();
    }
}

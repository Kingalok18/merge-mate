package com.mergemate.service.ai;

import com.mergemate.dto.AiReviewResult;
import com.mergemate.dto.BuildErrorExplanation;
import com.mergemate.entity.BuildErrorType;
import com.mergemate.entity.RiskLevel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Stand-in for Gemini (app.ai.fake=true): tests and demos run offline and give the same
 * result every time. Each sample PR in sample-data/prs/<name>/ can have a fake-ai.json
 * with the answer to return for that PR (matched by PR title). Other PRs get a short default answer.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.ai.fake", havingValue = "true", matchIfMissing = true)
public class FakeAiService implements AiReviewService {

    private final Map<String, AiReviewResult> cannedByTitle = new HashMap<>();
    private volatile ReviewPrompt lastPrompt;
    private volatile String lastBuildLog;

    public FakeAiService(ObjectMapper objectMapper) throws IOException {
        var resolver = new PathMatchingResourcePatternResolver();
        for (Resource answer : resolver.getResources("classpath*:sample-data/prs/*/fake-ai.json")) {
            Resource webhook = answer.createRelative("webhook.json");
            JsonNode payload = objectMapper.readTree(webhook.getContentAsByteArray());
            String title = payload.path("pull_request").path("title").asString();
            cannedByTitle.put(title, objectMapper.readValue(answer.getContentAsByteArray(), AiReviewResult.class));
        }
        log.info("FakeAiService loaded {} canned answers", cannedByTitle.size());
    }

    @Override
    public Optional<AiReviewResult> review(ReviewPrompt prompt) {
        lastPrompt = prompt;
        AiReviewResult canned = cannedByTitle.get(prompt.title());
        if (canned != null) {
            return Optional.of(canned);
        }
        return Optional.of(new AiReviewResult(
                List.of("Updates " + prompt.title(), "No obvious problems found by the offline reviewer."),
                List.of(), RiskLevel.LOW, 8));
    }

    /**
     * Offline build explanation: recognises the most common Maven failures by keywords
     * and quotes the important log line.
     */
    @Override
    public Optional<BuildErrorExplanation> explainBuild(String workflow, String job, String log) {
        lastBuildLog = log;
        if (log.contains("COMPILATION ERROR") || log.contains("cannot find symbol")
                || log.contains("cannot be applied to given types")) {
            String errorLine = errorLine(log, ".java:[");
            return Optional.of(new BuildErrorExplanation(BuildErrorType.COMPILE_ERROR,
                    "The Java code did not compile: " + errorLine,
                    "The code calls a method, class or variable in a way that doesn't match its definition, "
                            + "so the compiler stopped before any tests could run.",
                    "Open the file and line shown in the error, fix the call so it matches the method's "
                            + "parameters, then run `mvn compile` locally before pushing."));
        }
        if (log.contains("Tests run:") && (log.contains("FAILURE") || log.contains("<<< FAIL"))) {
            String errorLine = errorLine(log, "expected");
            return Optional.of(new BuildErrorExplanation(BuildErrorType.TEST_FAILURE,
                    "A unit test failed: " + errorLine,
                    "The test expected one value but the code produced another, so the code's behaviour "
                            + "changed (or the test is out of date).",
                    "Run the failing test locally with `mvn test -Dtest=<TestName>`, compare the expected "
                            + "and actual values, then fix the code or update the test."));
        }
        String errorLine = errorLine(log, "");
        if (log.contains("Could not resolve dependencies")) {
            return Optional.of(new BuildErrorExplanation(BuildErrorType.DEPENDENCY_ERROR,
                    "Maven could not download a dependency: " + errorLine,
                    "A library version in pom.xml doesn't exist or the repository is unreachable.",
                    "Check the dependency's groupId, artifactId and version in pom.xml."));
        }
        return Optional.of(new BuildErrorExplanation(BuildErrorType.OTHER,
                "The " + job + " job failed: " + errorLine,
                "The offline explainer could not recognise this kind of failure.",
                "Open the full log on GitHub and look for the first error message."));
    }

    /**
     * Offline answer: lists the retrieved pieces with citations, e.g.
     * "Relevant parts of the project: OrderService.placeOrder (...) [1], ..."
     * A question containing "[test:bad-citation]" gets an answer citing a piece that doesn't exist,
     * so tests can check the citation guard.
     */
    @Override
    public Optional<String> answerQuestion(String question, String context, List<ContextPiece> pieces,
                                           boolean insistOnCitations) {
        if (question.contains("[test:no-citation]")) {
            return Optional.of("The answer is somewhere in the project.");
        }
        StringBuilder answer = new StringBuilder("Relevant parts of the project: ");
        for (int i = 0; i < pieces.size(); i++) {
            if (i > 0) answer.append(i == pieces.size() - 1 ? " and " : ", ");
            answer.append(pieces.get(i).label()).append(" [").append(pieces.get(i).number()).append(']');
        }
        if (question.contains("[test:bad-citation]")) {
            answer.append(". See also [").append(pieces.size() + 7).append(']');
        }
        return Optional.of(answer.append('.').toString());
    }

    /** The most useful "[ERROR]" line: the first one containing hint, else the first one. */
    private static String errorLine(String log, String hint) {
        var errors = log.lines().filter(l -> l.startsWith("[ERROR]"))
                .map(l -> l.substring("[ERROR]".length()).trim()).filter(l -> !l.isEmpty()).toList();
        return errors.stream().filter(l -> l.contains(hint)).findFirst()
                .or(() -> errors.stream().findFirst())
                .orElse("(no [ERROR] line in the log)");
    }

    /** The last prompt "sent to the AI" - lets tests check that secrets were masked. */
    public ReviewPrompt getLastPrompt() {
        return lastPrompt;
    }

    public String getLastBuildLog() {
        return lastBuildLog;
    }
}

package com.mergemate.service.build;

import com.mergemate.TestUsers;
import com.mergemate.dto.RepoDto;
import com.mergemate.entity.BuildError;
import com.mergemate.entity.BuildErrorType;
import com.mergemate.repository.BuildErrorRepository;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import com.mergemate.service.ai.FakeAiService;
import com.mergemate.service.github.FakeGitHubClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class BuildErrorServiceTest {

    @Autowired BuildErrorService buildErrorService;
    @Autowired BuildErrorRepository buildErrorRepository;
    @Autowired RepoService repoService;
    @Autowired AuthService authService;
    @Autowired FakeAiService fakeAi;
    @Autowired FakeGitHubClient fakeGitHub;
    @Autowired ObjectMapper objectMapper;

    private RepoDto repo;

    @BeforeEach
    void setUp() {
        // run ids are globally unique, so start each test from a clean table
        buildErrorRepository.deleteAll();
        var me = TestUsers.create(authService, "builder");
        repo = repoService.addRepo(me.user().getId(), "demo-user/sample-shop");
    }

    private WorkflowRunEvent run(String sample) throws Exception {
        byte[] json = new ClassPathResource("sample-data/build-logs/" + sample + "/webhook.json").getContentAsByteArray();
        return WorkflowRunEvent.from(objectMapper.readTree(json));
    }

    @Test
    void failingTestIsExplainedAndCommented() throws Exception {
        BuildError e = buildErrorService.explain(repo.id(), run("failing-test")).orElseThrow();

        assertThat(e.getErrorType()).isEqualTo(BuildErrorType.TEST_FAILURE);
        assertThat(e.getExplanation()).contains("PriceCalculatorTest");
        assertThat(e.getPrNumber()).isEqualTo(1);
        assertThat(e.getCommentUrl()).contains("/pull/1#issuecomment-");

        var comment = fakeGitHub.listIssueComments("t", "demo-user/sample-shop", 1).stream()
                .filter(c -> c.body().contains("mergemate-build:90001")).findFirst().orElseThrow();
        assertThat(comment.body()).contains("build failed — a test failed").contains("**How to fix:**");
    }

    @Test
    void compileErrorIsRecognised() throws Exception {
        BuildError e = buildErrorService.explain(repo.id(), run("compile-error")).orElseThrow();
        assertThat(e.getErrorType()).isEqualTo(BuildErrorType.COMPILE_ERROR);
        assertThat(e.getExplanation()).contains("CheckoutController.java");
    }

    @Test
    void logIsCleanedAndMaskedBeforeTheAiSeesIt() throws Exception {
        buildErrorService.explain(repo.id(), run("failing-test"));
        String sent = fakeAi.getLastBuildLog();

        assertThat(sent.lines()).hasSize(BuildErrorService.LOG_LINES);
        assertThat(sent).doesNotContain("\u001B[").doesNotContain("2026-11-18T")
                .doesNotContain("ci-db-pass-42")
                .contains("expected: <212.40> but was: <236.00>");
    }

    @Test
    void sameRunIsNotExplainedTwice() throws Exception {
        assertThat(buildErrorService.explain(repo.id(), run("failing-test"))).isPresent();
        assertThat(buildErrorService.explain(repo.id(), run("failing-test"))).isEmpty();
        assertThat(buildErrorRepository.count()).isEqualTo(1);
    }
}

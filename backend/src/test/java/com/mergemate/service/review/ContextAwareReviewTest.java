package com.mergemate.service.review;

import com.mergemate.TestUsers;
import com.mergemate.dto.RepoDto;
import com.mergemate.entity.*;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import com.mergemate.service.github.FakeGitHubClient;
import com.mergemate.service.rag.IndexingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Phase 6: reviews that use the knowledge base (call map + related code) and post suggestions. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ContextAwareReviewTest {

    @Autowired PullRequestReviewService reviewService;
    @Autowired IndexingService indexingService;
    @Autowired RepoService repoService;
    @Autowired AuthService authService;
    @Autowired FakeGitHubClient fakeGitHub;
    @Autowired ObjectMapper objectMapper;

    private RepoDto repo;

    @BeforeEach
    void setUp() {
        var me = TestUsers.create(authService, "context");
        repo = repoService.addRepo(me.user().getId(), "demo-user/sample-shop");
    }

    private Review review(String fixture) throws Exception {
        byte[] json = new ClassPathResource("sample-data/prs/" + fixture + "/webhook.json").getContentAsByteArray();
        return reviewService.review(repo.id(), PullRequestEvent.from(objectMapper.readTree(json)));
    }

    @Test
    void signatureChangeWithForgottenCallerIsCaught() throws Exception {
        indexingService.index(repo.id());
        Review r = review("breaking-change");

        assertThat(r.getIssues()).filteredOn(i -> i.getIssueType() == IssueType.BREAKING_CHANGE).singleElement()
                .satisfies(i -> {
                    assertThat(i.getSource()).isEqualTo(IssueSource.RULE);
                    assertThat(i.getRelatedFile()).isEqualTo("src/main/java/com/shop/controller/CheckoutController.java");
                    assertThat(i.getRelatedLine()).isEqualTo(49);
                    assertThat(i.getMessage()).contains("now takes 3 parameters").contains("CheckoutController.preview");
                });
        assertThat(r.getBreakingChanges()).isEqualTo(1);
        assertThat(r.getRiskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(r.getChangedMethods()).isGreaterThanOrEqualTo(1);
        assertThat(r.getContextChunksUsed()).isBetween(1, 8);
        assertThat(r.getContextSources()).contains("CheckoutController.preview");

        String comment = fakeGitHub.listIssueComments("t", "demo-user/sample-shop", 8).stream()
                .filter(c -> c.body().contains(CommentBuilder.MARKER)).reduce((a, b) -> b).orElseThrow().body();
        assertThat(comment).contains("### 💥 Possible Breaking Changes").contains("CheckoutController.java:49")
                .contains("one-click fix");
    }

    @Test
    void nullBugGetsAOneClickSuggestionOnTheChangedLine() throws Exception {
        indexingService.index(repo.id());
        Review r = review("breaking-change");

        assertThat(r.getSuggestionsPosted()).isEqualTo(1);
        assertThat(fakeGitHub.inlineComments("demo-user/sample-shop", 8)).anySatisfy(c -> {
            assertThat(c.path()).isEqualTo("src/main/java/com/shop/service/PriceCalculator.java");
            assertThat(c.line()).isEqualTo(43);
            assertThat(c.startLine()).isNull();
            assertThat(c.body()).contains("```suggestion").contains("\"IN\".equals(region)");
        });
    }

    @Test
    void allCallersUpdatedMeansNoBreakingChange() throws Exception {
        indexingService.index(repo.id());
        Review r = review("breaking-change-all-updated");

        assertThat(r.getIssues()).noneMatch(i -> i.getIssueType() == IssueType.BREAKING_CHANGE);
        assertThat(r.getBreakingChanges()).isZero();
        assertThat(r.getChangedMethods()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void multiLineSuggestionForNullCheckBug() throws Exception {
        indexingService.index(repo.id());
        review("null-check-bug");

        assertThat(fakeGitHub.inlineComments("demo-user/sample-shop", 10)).anySatisfy(c -> {
            assertThat(c.startLine()).isEqualTo(19);
            assertThat(c.line()).isEqualTo(20);
            assertThat(c.body()).contains("orElseThrow");
        });
    }

    @Test
    void withoutKnowledgeBaseTheReviewIsDiffOnly() throws Exception {
        Review r = review("breaking-change");   // index not built

        assertThat(r.getBreakingChanges()).isZero();
        assertThat(r.getContextChunksUsed()).isZero();
        String comment = fakeGitHub.listIssueComments("t", "demo-user/sample-shop", 8).stream()
                .filter(c -> c.body().contains(CommentBuilder.MARKER)).reduce((a, b) -> b).orElseThrow().body();
        assertThat(comment).contains("Repository context not available");
    }

    @Test
    void noSuggestionsForFindingsWithoutAValidLine() throws Exception {
        indexingService.index(repo.id());
        Review r = review("hallucinated-finding");
        assertThat(r.getSuggestionsPosted()).isZero();   // the only suggested code was on an unchanged line
    }
}

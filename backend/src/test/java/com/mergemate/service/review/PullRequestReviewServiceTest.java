package com.mergemate.service.review;

import com.mergemate.TestUsers;
import com.mergemate.dto.RepoDto;
import com.mergemate.entity.*;
import com.mergemate.repository.ReviewRepository;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import com.mergemate.service.ai.FakeAiService;
import com.mergemate.service.github.FakeGitHubClient;
import com.mergemate.service.security.SecurityCheckService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs every sample pull request through the whole review pipeline (fake GitHub + fake AI). */
@SpringBootTest
@ActiveProfiles("test")
@Transactional   // lets us read review.getIssues() (lazy) in the test; review() itself doesn't need it
class PullRequestReviewServiceTest {

    @Autowired PullRequestReviewService reviewService;
    @Autowired ReviewRepository reviewRepository;
    @Autowired RepoService repoService;
    @Autowired AuthService authService;
    @Autowired FakeAiService fakeAi;
    @Autowired FakeGitHubClient fakeGitHub;
    @Autowired ObjectMapper objectMapper;

    private RepoDto repo;

    @BeforeEach
    void setUp() {
        var me = TestUsers.create(authService, "reviewer");
        repo = repoService.addRepo(me.user().getId(), "demo-user/sample-shop");
    }

    private PullRequestEvent event(String fixture) throws Exception {
        byte[] json = new ClassPathResource("sample-data/prs/" + fixture + "/webhook.json").getContentAsByteArray();
        return PullRequestEvent.from(objectMapper.readTree(json));
    }

    private Review review(String fixture) throws Exception {
        return reviewService.review(repo.id(), event(fixture));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "clean-small-change,   LOW",
            "feature-without-tests, MEDIUM",
            "aws-key-leak,         HIGH",
            "sql-injection,        HIGH",
            "large-change,         HIGH",
            "readme-only,          LOW",
            "hallucinated-finding, LOW"})
    void eachSamplePrGetsTheExpectedRisk(String fixture, RiskLevel expected) throws Exception {
        Review r = review(fixture);
        assertThat(r.getStatus()).isEqualTo(ReviewStatus.DONE);
        assertThat(r.getRiskLevel()).isEqualTo(expected);
        assertThat(r.getCommentUrl()).contains("/pull/");
    }

    @Test
    void awsKeyIsReportedAndMaskedBeforeTheAiSeesIt() throws Exception {
        Review r = review("aws-key-leak");

        assertThat(r.getAlerts()).extracting(SecurityAlert::getAlertType, SecurityAlert::getLineNumber)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(AlertType.AWS_KEY, 12),
                        org.assertj.core.groups.Tuple.tuple(AlertType.PASSWORD, 13));

        String sentToAi = fakeAi.getLastPrompt().diff();
        assertThat(sentToAi).doesNotContain("AKIAIOSFODNN7EXAMPLE").doesNotContain("Shop@12345")
                .contains(SecurityCheckService.MASK);
    }

    @Test
    void guardBlocksFindingForFileNotInThePr() throws Exception {
        Review r = review("hallucinated-finding");

        assertThat(r.getFindingsBlocked()).isEqualTo(1);
        assertThat(r.getIssues()).extracting(ReviewIssue::getFileName)
                .doesNotContain("src/main/java/com/shop/service/StockAlertService.java");
        // the finding on an unchanged line is kept, but only in the summary (no line, no suggestion)
        assertThat(r.getIssues()).filteredOn(i -> i.getIssueType() == IssueType.STYLE).singleElement()
                .satisfies(i -> {
                    assertThat(i.getLineNumber()).isNull();
                    assertThat(i.getSuggestedCode()).isNull();
                });
        assertThat(lastCommentBody(7)).contains("1 AI comment was removed by the grounding check");
    }

    @Test
    void validMultiLineSuggestionIsKept() throws Exception {
        Review r = review("sql-injection");
        assertThat(r.getIssues()).filteredOn(i -> i.getIssueType() == IssueType.SECURITY).singleElement()
                .satisfies(i -> {
                    assertThat(i.getLineNumber()).isEqualTo(22);
                    assertThat(i.getEndLine()).isEqualTo(23);
                    assertThat(i.getSuggestedCode()).contains("status = ?");
                });
    }

    @Test
    void sameCommitIsNotReviewedTwice() throws Exception {
        Review first = review("clean-small-change");
        Review again = review("clean-small-change");
        assertThat(again.getId()).isEqualTo(first.getId());
        assertThat(reviewRepository.countByRepoIdAndPrNumber(repo.id(), 1)).isEqualTo(1);
    }

    @Test
    void newPushUpdatesTheCommentInsteadOfAddingOne() throws Exception {
        PullRequestEvent pr = event("feature-without-tests");
        reviewService.review(repo.id(), pr);
        PullRequestEvent newPush = new PullRequestEvent(pr.number(), pr.title(), pr.author(),
                "f2a0000000000000000000000000000000000099", pr.baseSha(), pr.htmlUrl());
        Review second = reviewService.review(repo.id(), newPush);

        assertThat(reviewRepository.countByRepoIdAndPrNumber(repo.id(), 2)).isEqualTo(2);   // two reviews saved
        var ours = fakeGitHub.listIssueComments("t", "demo-user/sample-shop", 2).stream()
                .filter(c -> c.body().contains(CommentBuilder.MARKER)).toList();
        assertThat(ours).hasSize(1);                                          // but only one comment
        assertThat(ours.getFirst().body()).contains("f2a0000");               // showing the new commit
        assertThat(second.getCommentUrl()).isEqualTo(ours.getFirst().htmlUrl());
    }

    @Test
    void commentHasTheExpectedSections() throws Exception {
        review("aws-key-leak");
        String body = lastCommentBody(3);
        assertThat(body).startsWith(CommentBuilder.MARKER)
                .contains("**Risk:** 🔴 HIGH")
                .contains("### ⚠️ Security Alerts")
                .contains("AWS access key found in `src/main/resources/application.properties` (line 12)")
                .contains("Context: diff only")
                .contains("build the knowledge base")
                .doesNotContain("AKIAIOSFODNN7EXAMPLE");
    }

    private String lastCommentBody(int prNumber) {
        return fakeGitHub.listIssueComments("t", "demo-user/sample-shop", prNumber).stream()
                .filter(c -> c.body().contains(CommentBuilder.MARKER))
                .reduce((a, b) -> b).orElseThrow().body();
    }
}

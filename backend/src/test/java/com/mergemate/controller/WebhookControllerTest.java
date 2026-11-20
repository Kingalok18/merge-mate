package com.mergemate.controller;

import com.mergemate.TestUsers;
import com.mergemate.dto.RepoDto;
import com.mergemate.security.WebhookSignature;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import com.mergemate.service.build.BuildErrorService;
import com.mergemate.service.review.PullRequestReviewService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebhookControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AuthService authService;
    @Autowired RepoService repoService;
    @MockitoBean PullRequestReviewService reviewService;   // only check that the work is started
    @MockitoBean BuildErrorService buildErrorService;

    private RepoDto repo;
    private byte[] samplePayload;

    @BeforeEach
    void setUp() throws Exception {
        var me = TestUsers.create(authService, "hooks");
        repo = repoService.addRepo(me.user().getId(), "demo-user/sample-shop");
        samplePayload = new ClassPathResource("sample-data/prs/clean-small-change/webhook.json")
                .getContentAsByteArray();
    }

    @Test
    void correctlySignedPullRequestIsAccepted() throws Exception {
        mvc.perform(post("/api/webhook/" + repo.id())
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", WebhookSignature.sign(repo.webhookSecret(), samplePayload))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(samplePayload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.action").value("REVIEW"));

        verify(reviewService).reviewAsync(eq(repo.id()), argThat(pr -> pr.number() == 1
                && pr.headSha().equals("c1ea0000000000000000000000000000000000a1")));
    }

    @Test
    void failedBuildStartsTheExplainer() throws Exception {
        byte[] run = new ClassPathResource("sample-data/build-logs/failing-test/webhook.json").getContentAsByteArray();
        mvc.perform(post("/api/webhook/" + repo.id())
                        .header("X-GitHub-Event", "workflow_run")
                        .header("X-Hub-Signature-256", WebhookSignature.sign(repo.webhookSecret(), run))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(run))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.action").value("EXPLAIN_BUILD"));

        verify(buildErrorService).explainAsync(eq(repo.id()), argThat(r -> r.runId() == 90001 && r.prNumber() == 1));
        verifyNoInteractions(reviewService);
    }

    @Test
    void wrongSignatureGives401() throws Exception {
        mvc.perform(post("/api/webhook/" + repo.id())
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", WebhookSignature.sign("wrong-secret", samplePayload))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(samplePayload))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(reviewService);
    }

    @Test
    void missingSignatureGives401() throws Exception {
        mvc.perform(post("/api/webhook/" + repo.id())
                        .header("X-GitHub-Event", "pull_request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(samplePayload))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownRepoGivesSame401AsBadSignature() throws Exception {
        mvc.perform(post("/api/webhook/999999")
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", WebhookSignature.sign(repo.webhookSecret(), samplePayload))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(samplePayload))
                .andExpect(status().isUnauthorized());
    }
}

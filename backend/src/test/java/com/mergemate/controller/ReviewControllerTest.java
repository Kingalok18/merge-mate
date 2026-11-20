package com.mergemate.controller;

import com.mergemate.TestUsers;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import com.mergemate.service.review.PullRequestEvent;
import com.mergemate.service.review.PullRequestReviewService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReviewControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AuthService authService;
    @Autowired RepoService repoService;
    @Autowired PullRequestReviewService reviewService;
    @Autowired ObjectMapper objectMapper;

    private TestUsers.Login me;
    private Long reviewId;

    @BeforeEach
    void setUp() throws Exception {
        me = TestUsers.create(authService, "dash");
        var repo = repoService.addRepo(me.user().getId(), "demo-user/sample-shop");
        for (String fixture : new String[]{"clean-small-change", "aws-key-leak"}) {
            byte[] json = new ClassPathResource("sample-data/prs/" + fixture + "/webhook.json").getContentAsByteArray();
            reviewId = reviewService.review(repo.id(), PullRequestEvent.from(objectMapper.readTree(json))).getId();
        }
    }

    @Test
    void historyIsPagedAndFilteredByRisk() throws Exception {
        mvc.perform(get("/api/reviews").header("Authorization", me.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].repoName").value("demo-user/sample-shop"));
        mvc.perform(get("/api/reviews?risk=HIGH").header("Authorization", me.bearer()))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].securityAlerts").value(2));
    }

    @Test
    void detailShowsIssuesAndAlerts() throws Exception {
        mvc.perform(get("/api/reviews/" + reviewId).header("Authorization", me.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.riskLevel").value("HIGH"))
                .andExpect(jsonPath("$.alerts", hasSize(2)))
                .andExpect(jsonPath("$.issues[0].type").value("SECURITY"))
                .andExpect(jsonPath("$.prUrl").value("https://github.com/demo-user/sample-shop/pull/3"));
    }

    @Test
    void otherUsersGet403() throws Exception {
        var stranger = TestUsers.create(authService, "nosy");
        mvc.perform(get("/api/reviews/" + reviewId).header("Authorization", stranger.bearer()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/reviews").header("Authorization", stranger.bearer()))
                .andExpect(jsonPath("$.content", empty()));
    }

    @Test
    void dashboardStatsAndCsv() throws Exception {
        mvc.perform(get("/api/dashboard/stats").header("Authorization", me.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prsReviewed").value(2))
                .andExpect(jsonPath("$.securityAlerts").value(2))
                .andExpect(jsonPath("$.riskCounts.HIGH").value(1))
                .andExpect(jsonPath("$.riskCounts.LOW").value(1))
                .andExpect(jsonPath("$.reviewsPerWeek", hasSize(8)))
                .andExpect(jsonPath("$.reviewsPerWeek[7].count").value(2))
                .andExpect(jsonPath("$.recent", hasSize(2)));

        mvc.perform(get("/api/reviews/export").header("Authorization", me.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("mergemate-reviews.csv")))
                .andExpect(content().string(startsWith("id,repository,pr_number")))
                .andExpect(content().string(containsString("\"Store invoice PDFs in S3\"")));
    }
}

package com.mergemate.controller;

import com.mergemate.TestUsers;
import com.mergemate.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RepoControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AuthService authService;

    private ResultActions addRepo(String bearer, String fullName) throws Exception {
        return mvc.perform(post("/api/repos").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"" + fullName + "\"}"));
    }

    private long idOf(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("^\\{\"id\":(\\d+).*", "$1"));
    }

    @Test
    void withoutTokenGives401() throws Exception {
        mvc.perform(get("/api/repos")).andExpect(status().isUnauthorized());
    }

    @Test
    void listsGitHubReposWithAddableFlag() throws Exception {
        var me = TestUsers.create(authService, "lister");
        mvc.perform(get("/api/repos/github").header("Authorization", me.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].fullName").value("demo-user/sample-shop"))
                .andExpect(jsonPath("$[0].canAdd").value(true))
                .andExpect(jsonPath("$[2].canAdd").value(false));
    }

    @Test
    void addRepoCreatesWebhookAndSecret() throws Exception {
        var me = TestUsers.create(authService, "adder");
        long id = idOf(addRepo(me.bearer(), "demo-user/sample-shop")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("demo-user/sample-shop"))
                .andExpect(jsonPath("$.webhookActive").value(true))
                .andExpect(jsonPath("$.webhookSecret", hasLength(64)))
                .andExpect(jsonPath("$.indexStatus").value("NOT_INDEXED")));

        mvc.perform(get("/api/repos").header("Authorization", me.bearer()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].webhookUrl").value("http://localhost:8080/api/webhook/" + id));

        // the same repo again is a conflict; the GitHub list now marks it as added
        addRepo(me.bearer(), "demo-user/sample-shop").andExpect(status().isConflict());
        mvc.perform(get("/api/repos/github").header("Authorization", me.bearer()))
                .andExpect(jsonPath("$[0].alreadyAdded").value(true));
    }

    @Test
    void repoWithoutAdminRightsCannotBeAdded() throws Exception {
        var me = TestUsers.create(authService, "noadmin");
        addRepo(me.bearer(), "acme-corp/company-website").andExpect(status().isForbidden());
    }

    @Test
    void unknownOrBadlyNamedRepo() throws Exception {
        var me = TestUsers.create(authService, "typo");
        addRepo(me.bearer(), "demo-user/does-not-exist").andExpect(status().isNotFound());
        addRepo(me.bearer(), "not a repo name").andExpect(status().isBadRequest());
    }

    @Test
    void otherUsersCannotTouchMyRepo() throws Exception {
        var owner = TestUsers.create(authService, "owner");
        var stranger = TestUsers.create(authService, "stranger");
        long id = idOf(addRepo(owner.bearer(), "demo-user/notes-app").andExpect(status().isCreated()));

        mvc.perform(delete("/api/repos/" + id).header("Authorization", stranger.bearer()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/repos/" + id + "/webhook").header("Authorization", stranger.bearer()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/repos").header("Authorization", stranger.bearer()))
                .andExpect(jsonPath("$", empty()));

        mvc.perform(delete("/api/repos/" + id).header("Authorization", owner.bearer()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/repos").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$", empty()));
    }
}

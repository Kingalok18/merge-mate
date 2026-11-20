package com.mergemate.controller;

import com.mergemate.dto.GitHubProfile;
import com.mergemate.entity.User;
import com.mergemate.repository.UserRepository;
import com.mergemate.security.TokenCipher;
import com.mergemate.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AuthService authService;
    @Autowired UserRepository userRepository;
    @Autowired TokenCipher tokenCipher;

    @Test
    void protectedEndpointWithoutTokenGives401() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidTokenGives401() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void configIsPublicAndShowsGitHubLoginUrl() throws Exception {
        mvc.perform(get("/api/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.githubLoginUrl").value("http://localhost:8080/oauth2/authorization/github"))
                .andExpect(jsonPath("$.demoLogin").value(true));
    }

    @Test
    void demoLoginThenMeReturnsTheUser() throws Exception {
        String body = mvc.perform(post("/api/auth/demo-login"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.login").value("demo-user"))
                .andReturn().getResponse().getContentAsString();
        String token = body.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.login").value("demo-user"));
    }

    @Test
    void githubLoginCreatesUserOnceAndStoresTokenEncrypted() {
        var profile = new GitHubProfile(987654L, "octocat", "The Octocat", null, "https://avatar");
        User first = authService.loginWithGitHub(profile, "gho_first");
        User second = authService.loginWithGitHub(
                new GitHubProfile(987654L, "octocat-renamed", "The Octocat", null, null), "gho_second");

        assertThat(second.getId()).isEqualTo(first.getId());          // same GitHub id -> same user
        User saved = userRepository.findById(first.getId()).orElseThrow();
        assertThat(saved.getLogin()).isEqualTo("octocat-renamed");     // profile refreshed
        assertThat(saved.getGithubTokenEnc()).doesNotContain("gho_");  // never stored in plain text
        assertThat(tokenCipher.decrypt(saved.getGithubTokenEnc())).isEqualTo("gho_second");
    }
}

package com.mergemate.service;

import com.mergemate.config.AppProperties;
import com.mergemate.dto.AuthResponse;
import com.mergemate.dto.GitHubProfile;
import com.mergemate.dto.UserDto;
import com.mergemate.entity.User;
import com.mergemate.exception.ApiException;
import com.mergemate.repository.UserRepository;
import com.mergemate.security.JwtUtil;
import com.mergemate.security.TokenCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    /** GitHub id used for the offline demo user (real GitHub ids are positive). */
    static final long DEMO_GITHUB_ID = -1L;

    private final UserRepository userRepository;
    private final TokenCipher tokenCipher;
    private final JwtUtil jwtUtil;
    private final AppProperties props;

    /**
     * Called after a successful "Sign in with GitHub".
     * Creates the user the first time, otherwise refreshes the profile and token.
     */
    @Transactional
    public User loginWithGitHub(GitHubProfile profile, String accessToken) {
        User user = userRepository.findByGithubId(profile.githubId()).orElseGet(User::new);
        user.setGithubId(profile.githubId());
        user.setLogin(profile.login());
        user.setName(profile.name());
        user.setEmail(profile.email());
        user.setAvatarUrl(profile.avatarUrl());
        if (accessToken != null) {
            user.setGithubTokenEnc(tokenCipher.encrypt(accessToken));
        }
        user.setLastLoginAt(LocalDateTime.now());
        return userRepository.save(user);
    }

    /** Offline demo login (only allowed in fake mode; checked by the controller). */
    @Transactional
    public AuthResponse demoLogin() {
        var profile = new GitHubProfile(DEMO_GITHUB_ID, "demo-user", "Demo User", null, null);
        return issueToken(loginWithGitHub(profile, null));
    }

    public AuthResponse issueToken(User user) {
        return new AuthResponse(jwtUtil.generateToken(user.getId(), user.getLogin()), UserDto.from(user));
    }

    public UserDto getUser(Long id) {
        return userRepository.findById(id).map(UserDto::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
    }

    /** The user's GitHub token in plain text, used to call the GitHub API for them. */
    public String getGitHubToken(User user) {
        if (user.getGithubTokenEnc() == null) {
            if (props.github().fake()) {
                return "fake-token";   // demo user in offline mode; FakeGitHubClient ignores it
            }
            throw new ApiException(HttpStatus.BAD_REQUEST, "No GitHub token. Please sign in with GitHub again.");
        }
        return tokenCipher.decrypt(user.getGithubTokenEnc());
    }
}

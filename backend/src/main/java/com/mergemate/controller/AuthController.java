package com.mergemate.controller;

import com.mergemate.config.AppProperties;
import com.mergemate.dto.AuthResponse;
import com.mergemate.dto.UserDto;
import com.mergemate.exception.ApiException;
import com.mergemate.security.CurrentUser;
import com.mergemate.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Real login happens through GitHub:
 *   browser -> /oauth2/authorization/github -> GitHub -> OAuth2LoginSuccessHandler
 * This controller only has the small extra endpoints the React app needs.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AppProperties props;

    /**
     * Tells the login page where the GitHub button goes and if demo login is allowed.
     * The path is relative: the browser uses the same backend address it already talks to
     * (PUBLIC_URL may be an ngrok address meant only for GitHub webhooks).
     */
    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of(
                "githubLoginPath", "/oauth2/authorization/github",
                "demoLogin", props.github().fake());
    }

    /** Offline login as "demo-user"; only works in fake mode. */
    @PostMapping("/demo-login")
    public AuthResponse demoLogin() {
        if (!props.github().fake()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Demo login is turned off. Please sign in with GitHub.");
        }
        return authService.demoLogin();
    }

    @GetMapping("/me")
    public UserDto me(@AuthenticationPrincipal CurrentUser user) {
        return authService.getUser(user.id());
    }
}

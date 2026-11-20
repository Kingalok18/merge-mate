package com.mergemate.security;

import com.mergemate.config.AppProperties;
import com.mergemate.dto.GitHubProfile;
import com.mergemate.entity.User;
import com.mergemate.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Runs after GitHub sends the user back to us.
 * 1. read the GitHub profile + access token
 * 2. create/update our User row (token stored encrypted)
 * 3. create our own JWT and redirect to the React app with it
 */
@Component
@RequiredArgsConstructor
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

    private final AuthService authService;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final AppProperties props;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        var oauthToken = (OAuth2AuthenticationToken) authentication;
        OAuth2User gh = oauthToken.getPrincipal();

        OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                oauthToken.getAuthorizedClientRegistrationId(), oauthToken.getName());
        String accessToken = client.getAccessToken().getTokenValue();

        var profile = new GitHubProfile(
                ((Number) gh.getAttribute("id")).longValue(),
                gh.getAttribute("login"),
                gh.getAttribute("name"),
                gh.getAttribute("email"),
                gh.getAttribute("avatar_url"));
        User user = authService.loginWithGitHub(profile, accessToken);

        // The session was only needed during the OAuth redirect; the app uses the JWT from now on.
        authorizedClientService.removeAuthorizedClient(
                oauthToken.getAuthorizedClientRegistrationId(), oauthToken.getName());
        if (request.getSession(false) != null) {
            request.getSession(false).invalidate();
        }

        String jwt = authService.issueToken(user).token();
        // Token goes in the URL fragment (#), which browsers never send to servers.
        response.sendRedirect(props.frontendUrl() + "/auth/callback#token=" + jwt);
    }
}

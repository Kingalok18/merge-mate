package com.mergemate.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stops the app from starting in real mode with the placeholder secrets from application.yml.
 * Anyone who knows a default JWT secret could forge login tokens, so this is not optional.
 * (In fake/demo mode the defaults are allowed, so the project runs out of the box.)
 */
@Component
public class StartupChecks implements ApplicationRunner {

    private final AppProperties props;
    private final String githubClientId;

    public StartupChecks(AppProperties props,
                         @Value("${spring.security.oauth2.client.registration.github.client-id}") String githubClientId) {
        this.props = props;
        this.githubClientId = githubClientId;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (props.github().fake()) {
            return;
        }
        List<String> problems = new ArrayList<>();
        if (props.jwt().secret().startsWith("change-me")) problems.add("JWT_SECRET");
        if (props.tokenKey().startsWith("change-me")) problems.add("TOKEN_KEY");
        if ("not-set".equals(githubClientId)) problems.add("GITHUB_CLIENT_ID / GITHUB_CLIENT_SECRET");
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Real mode (GITHUB_FAKE=false) needs these set in local.properties: "
                    + String.join(", ", problems));
        }
    }
}

package com.prayas.platform.auth;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Safety net for the "local" profile, which switches OFF the captcha, raises the
 * rate limit to 1000/hour and turns ON the "Test as" impersonation switch.
 * The app refuses to start if "local" is combined with anything that looks like
 * a real deployment: a prod profile, or a frontend origin that is not this machine.
 */
@Component
@Profile("local")
public class LocalProfileGuard {

    private final Environment environment;
    private final String frontendOrigin;

    public LocalProfileGuard(Environment environment, @Value("${prayas.frontend.origin}") String frontendOrigin) {
        this.environment = environment;
        this.frontendOrigin = frontendOrigin;
    }

    @PostConstruct
    void refuseToRunLikeProduction() {
        if (environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            throw new IllegalStateException(
                    "Refusing to start: the 'local' profile (no captcha, user impersonation) "
                            + "must never be combined with a prod profile.");
        }
        boolean onThisMachine = frontendOrigin.startsWith("http://localhost")
                || frontendOrigin.startsWith("http://127.0.0.1");
        if (!onThisMachine) {
            throw new IllegalStateException(
                    "Refusing to start: the 'local' profile is only for this machine, but FRONTEND_ORIGIN is "
                            + frontendOrigin + ". Remove the 'local' profile for a real deployment.");
        }
    }
}

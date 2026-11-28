package com.prayas.platform.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;

/** Messages written by this application reach people; messages from libraries and the JDK do not. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void passesOnAnApplicationMessage() {
        ProblemDetail p = handler.conflict(new IllegalStateException("You can't delete your own account."));
        assertThat(p.getDetail()).isEqualTo("You can't delete your own account.");
    }

    @Test
    void hidesAJdkMessage() {
        IllegalArgumentException fromJdk;
        try {
            Thread.State.valueOf("NOT_A_STATE"); // the JDK throws, with the enum's internals in the message
            throw new AssertionError("expected the JDK to throw");
        } catch (IllegalArgumentException e) {
            fromJdk = e;
        }
        assertThat(fromJdk.getMessage()).contains("NOT_A_STATE");

        ProblemDetail p = handler.badRequest(fromJdk);
        assertThat(p.getDetail()).doesNotContain("NOT_A_STATE").doesNotContain("Thread");
    }
}

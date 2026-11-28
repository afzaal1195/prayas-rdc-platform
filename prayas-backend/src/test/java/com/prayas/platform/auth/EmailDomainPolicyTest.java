package com.prayas.platform.auth;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Who counts as a real institute Google account at sign-in. */
class EmailDomainPolicyTest {

    private final EmailDomainPolicy policy = new EmailDomainPolicy("iith.ac.in");

    private Map<String, Object> google(String email, Object verified, String hd) {
        Map<String, Object> m = new HashMap<>();
        m.put("email", email);
        m.put("email_verified", verified);
        if (hd != null) {
            m.put("hd", hd);
        }
        return m;
    }

    @Test
    void acceptsAVerifiedWorkspaceAccount() {
        assertThat(policy.isTrustedGoogleAccount(google("a@iith.ac.in", true, "iith.ac.in"), true)).isTrue();
    }

    @Test
    void rejectsAnUnverifiedEmail() {
        assertThat(policy.isTrustedGoogleAccount(google("a@iith.ac.in", false, "iith.ac.in"), true)).isFalse();
        assertThat(policy.isTrustedGoogleAccount(google("a@iith.ac.in", null, "iith.ac.in"), true)).isFalse();
    }

    @Test
    void rejectsAPersonalAccountThatOnlyLooksLikeAnInstituteAddress() {
        // no "hd": not a member of the institute's Google Workspace
        assertThat(policy.isTrustedGoogleAccount(google("a@iith.ac.in", true, null), true)).isFalse();
        assertThat(policy.isTrustedGoogleAccount(google("a@iith.ac.in", true, "gmail.com"), true)).isFalse();
    }

    @Test
    void theHostedDomainCheckCanBeSwitchedOff() {
        assertThat(policy.isTrustedGoogleAccount(google("a@iith.ac.in", true, null), false)).isTrue();
        // ...but the email text and verification still apply
        assertThat(policy.isTrustedGoogleAccount(google("a@gmail.com", true, null), false)).isFalse();
        assertThat(policy.isTrustedGoogleAccount(google("a@iith.ac.in", false, null), false)).isFalse();
    }

    @Test
    void rejectsLookalikeDomainsAndMissingValues() {
        assertThat(policy.isTrustedGoogleAccount(google("a@notiith.ac.in", true, "notiith.ac.in"), true)).isFalse();
        assertThat(policy.isTrustedGoogleAccount(Map.of(), true)).isFalse();
        assertThat(policy.isTrustedGoogleAccount(null, true)).isFalse();
    }
}

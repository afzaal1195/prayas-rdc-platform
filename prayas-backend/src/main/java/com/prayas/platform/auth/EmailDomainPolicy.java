package com.prayas.platform.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * The one definition of "is this an institute email address?", shared by
 * Google sign-in (SecurityConfig) and the admin screen that creates staff
 * accounts -- so an account can never be created that sign-in would refuse.
 *
 * Accepts the exact domain and any subdomain of it (someone@cse.iith.ac.in
 * for iith.ac.in), but compares only the part after the last '@', so a
 * lookalike such as someone@notiith.ac.in is rejected.
 */
@Component
public class EmailDomainPolicy {

    private final String allowedDomain;

    public EmailDomainPolicy(@Value("${prayas.auth.allowed-email-domain}") String allowedDomain) {
        this.allowedDomain = allowedDomain.toLowerCase();
    }

    public boolean isAllowed(String email) {
        if (email == null) {
            return false;
        }
        int at = email.lastIndexOf('@');
        if (at < 0) {
            return false;
        }
        String domain = email.substring(at + 1).toLowerCase();
        return domain.equals(allowedDomain) || domain.endsWith("." + allowedDomain);
    }

    /**
     * Is this Google account really the institute's? Besides the email text, Google must say the
     * address is VERIFIED, and (when requireHostedDomain is on) the account must belong to the
     * institute's Google Workspace -- the "hd" claim. Without those, a personal Google account
     * that merely lists an @iith.ac.in address could pass an email-text check.
     */
    public boolean isTrustedGoogleAccount(Map<String, Object> attributes, boolean requireHostedDomain) {
        if (attributes == null || !isAllowed(asString(attributes.get("email")))) {
            return false;
        }
        Object verified = attributes.get("email_verified");
        boolean emailVerified = Boolean.TRUE.equals(verified) || "true".equalsIgnoreCase(asString(verified));
        if (!emailVerified) {
            return false;
        }
        if (requireHostedDomain) {
            String hd = asString(attributes.get("hd"));
            return hd != null && isAllowed("someone@" + hd);
        }
        return true;
    }

    private static String asString(Object value) {
        return value == null ? null : value.toString();
    }

    public String allowedDomain() {
        return allowedDomain;
    }
}

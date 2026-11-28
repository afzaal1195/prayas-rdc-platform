package com.prayas.platform.auth;

import com.prayas.platform.tour.PublicSubmitRateLimitFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.prayas.platform.user.AppUser;
import com.prayas.platform.user.AppUserRepository;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.function.Supplier;

/**
 * Two audiences, two trust levels:
 *  - /api/v1/public/**  no login; protected by captcha + honeypot + rate
 *    limit in the service layer instead (see PublicSubmitRateLimitFilter).
 *  - everything else    Google OAuth2 login, restricted below to accounts
 *    on the institute's email domain. A restricted-domain login still
 *    needs a matching app_user row (see CurrentUserArgumentResolver) --
 *    domain-matching only keeps random Gmail accounts out, it does not
 *    grant access by itself.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final EmailDomainPolicy emailDomainPolicy;
    private final AppUserRepository appUserRepository;

    public SecurityConfig(EmailDomainPolicy emailDomainPolicy, AppUserRepository appUserRepository) {
        this.emailDomainPolicy = emailDomainPolicy;
        this.appUserRepository = appUserRepository;
    }

    @Value("${prayas.auth.allowed-email-domain}")
    private String allowedEmailDomain;

    /** Turn off only if the institute's Google accounts don't carry the Workspace "hd" claim. */
    @Value("${prayas.auth.require-hosted-domain:true}")
    private boolean requireHostedDomain;

    @Value("${prayas.frontend.origin}")
    private String frontendOrigin;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, PublicSubmitRateLimitFilter rateLimitFilter,
                                            ClientRegistrationRepository clientRegistrationRepository,
                                            ObjectProvider<DevActAsFilter> devActAsFilter)
            throws Exception {
        http
            // Referrer-Policy on every response (Spring Security sends none by default).
            .headers(headers -> headers.referrerPolicy(referrer -> referrer.policy(
                    org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter
                            .ReferrerPolicy.NO_REFERRER)))
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            // CSRF is ON for every staff request (anything that changes data
            // needs the X-XSRF-TOKEN header). Only the anonymous public form is
            // exempt: it has no session to hijack. The token lives in a cookie
            // the React app can read (axios copies it into the header for us).
            .csrf(csrf -> csrf
                    .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                    .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                    .ignoringRequestMatchers("/api/v1/public/**"))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/v1/public/**", "/actuator/health", "/error").permitAll()
                // A Google account on the institute domain is NOT enough: the whole
                // staff API (and the API docs) also needs an active app_user row.
                .requestMatchers("/api/v1/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                    .access(activeStaffOnly())
                .anyRequest().authenticated())
            .exceptionHandling(ex -> ex
                    .defaultAuthenticationEntryPointFor(
                            apiUnauthorizedEntryPoint(), new AntPathRequestMatcher("/api/v1/**"))
                    .accessDeniedHandler(jsonAccessDeniedHandler()))
            .oauth2Login(oauth2 -> oauth2
                .authorizationEndpoint(endpoint -> endpoint
                        .authorizationRequestResolver(accountPickerResolver(clientRegistrationRepository)))
                .defaultSuccessUrl(frontendOrigin + "/staff", true)
                // A rejected login (wrong domain, no app_user row, etc.) lands
                // back on our own login screen with a query flag instead of
                // Spring's default whitelabel "/login?error" page, which has
                // no path back into the app.
                .failureUrl(frontendOrigin + "/staff?error=access_denied")
                .userInfoEndpoint(userInfo -> userInfo.userService(domainRestrictedUserService())))
            .logout(logout -> logout
                // Log out is a POST (default) so another website cannot log
                // someone out with a plain link or image. The React app calls it
                // with the CSRF token and then navigates itself, so the server
                // just answers 204 instead of redirecting.
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                // Also forget any local "test as" choice, so it can't silently
                // re-apply at the next sign-in. (A no-op cookie name everywhere else.)
                .deleteCookies(DevActAsFilter.COOKIE_NAME))
            .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
            // Spring only writes the CSRF cookie when something asks for the
            // token; this makes sure every response carries it.
            .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class);
        // Only present under the "local" profile -- a no-op everywhere else.
        devActAsFilter.ifAvailable(filter -> http.addFilterAfter(filter, SecurityContextHolderFilter.class));
        return http.build();
    }

    /** True only for a signed-in Google user whose email has an ACTIVE app_user row. */
    private AuthorizationManager<RequestAuthorizationContext> activeStaffOnly() {
        return (Supplier<Authentication> authentication, RequestAuthorizationContext context) -> {
            Authentication auth = authentication.get();
            boolean allowed = false;
            if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof OAuth2User user) {
                String email = user.getAttribute("email");
                allowed = email != null && appUserRepository.findByEmailIgnoreCase(email)
                        .filter(AppUser::isActive)
                        .isPresent();
            }
            return new AuthorizationDecision(allowed);
        };
    }

    /** A clean JSON 403 (the frontend shows "detail") instead of Spring's empty default. */
    private org.springframework.security.web.access.AccessDeniedHandler jsonAccessDeniedHandler() {
        return (request, response, accessDeniedException) -> {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            String detail = accessDeniedException instanceof CsrfException
                    ? "Your session check failed. Reload the page and try again."
                    : "This account is not set up for PRAYAS staff access. Ask an admin to add it.";
            response.getWriter().write("{\"detail\":\"" + detail + "\"}");
        };
    }

    /**
     * The default OAuth2 entry point redirects an unauthenticated request to
     * Google's login page -- fine for a browser navigating there directly,
     * useless for a fetch() call from the React app checking "am I logged
     * in?" (a redirect through Google isn't something fetch can usefully
     * follow). API requests get a clean 401 instead, so the frontend can
     * show its own login button.
     */
    private org.springframework.security.web.AuthenticationEntryPoint apiUnauthorizedEntryPoint() {
        return (request, response, authException) -> {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"detail\":\"Not logged in.\"}");
        };
    }

    /**
     * Without this, once a browser has authenticated with Google once,
     * clicking "Sign in with Google" again silently retries that same
     * account with no picker shown -- so a rejected non-institute account
     * looked like it was "stuck" with no way to choose a different one.
     * Forcing prompt=select_account makes Google show the account chooser
     * on every attempt.
     */
    private OAuth2AuthorizationRequestResolver accountPickerResolver(ClientRegistrationRepository repo) {
        DefaultOAuth2AuthorizationRequestResolver resolver =
                new DefaultOAuth2AuthorizationRequestResolver(repo, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(customizer ->
                customizer.additionalParameters(params -> params.put("prompt", "select_account")));
        return resolver;
    }

    /**
     * The React dev server runs on a different origin (port) than this API,
     * so the browser blocks cross-origin requests unless we explicitly allow
     * it here. allowCredentials(true) is needed because staff endpoints rely
     * on the session cookie -- which means the origin can't be a wildcard,
     * it has to be this exact configured value.
     */
    private CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(frontendOrigin));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    /**
     * Rejects the OAuth2 login outright if the Google account's email isn't
     * on the institute domain, before Spring Security ever creates a
     * session for it.
     */
    private DefaultOAuth2UserService domainRestrictedUserService() {
        DefaultOAuth2UserService delegate = new DefaultOAuth2UserService();
        return new DefaultOAuth2UserService() {
            @Override
            public OAuth2User loadUser(OAuth2UserRequest request) {
                OAuth2User user = delegate.loadUser(request);
                if (!emailDomainPolicy.isTrustedGoogleAccount(user.getAttributes(), requireHostedDomain)) {
                    throw new OAuth2AuthenticationException(
                            "Only @" + allowedEmailDomain + " accounts may sign in");
                }
                return user;
            }
        };
    }

    @Value("${prayas.tour.rate-limit-per-hour:5}")
    private int rateLimitPerHour;

    /** Set to true ONLY behind a proxy that overwrites X-Forwarded-For (see application-prod.yml). */
    @Value("${prayas.rate-limit.trust-forwarded-for:false}")
    private boolean trustForwardedFor;

    @Bean
    public PublicSubmitRateLimitFilter publicSubmitRateLimitFilter() {
        return new PublicSubmitRateLimitFilter(rateLimitPerHour, trustForwardedFor);
    }
}
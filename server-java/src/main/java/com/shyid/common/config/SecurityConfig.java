package com.shyid.common.config;

import com.shyid.common.security.AbsoluteSessionTimeoutFilter;
import com.shyid.common.security.ApiAccessDeniedHandler;
import com.shyid.common.security.ApiAuthenticationEntryPoint;
import com.shyid.common.security.CsrfSession;
import com.shyid.common.security.NoStoreFilter;
import com.shyid.common.security.PasswordChangeRequiredFilter;
import com.shyid.common.security.StepUpAuthorizationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String CSP = contentSecurityPolicy("'self'");

    public static String contentSecurityPolicy(String formAction) {
        return contentSecurityPolicy(formAction, null);
    }
    public static String contentSecurityPolicy(String formAction, String scriptSource) {
        String scriptSrc = "script-src 'self'";
        if (scriptSource != null && !scriptSource.isBlank()) {
            scriptSrc = scriptSrc + " " + scriptSource;
        }
        return String.join("; ",
                "default-src 'self'",
                scriptSrc,
                "style-src 'self' 'unsafe-inline'",
                "img-src 'self' data: https:",
                "connect-src 'self'",
                "frame-ancestors 'none'",
                "base-uri 'self'",
                "form-action " + formAction
        );
    }

    private final ShyIdProperties properties;

    public SecurityConfig(ShyIdProperties properties) {
        this.properties = properties;
    }

    @Bean
    @Order(2)
    SecurityFilterChain applicationSecurity(HttpSecurity http, ObjectMapper objectMapper,
                                            CsrfTokenRepository csrfTokenRepository,
                                            CsrfTokenRequestHandler csrfTokenRequestHandler,
                                            AbsoluteSessionTimeoutFilter absoluteSessionTimeoutFilter,
                                            PasswordChangeRequiredFilter passwordChangeRequiredFilter,
                                            StepUpAuthorizationFilter stepUpAuthorizationFilter,
                                            NoStoreFilter noStoreFilter,
                                            RequestCache requestCache) throws Exception {
        http.requestCache(cache -> cache.requestCache(requestCache));
        http.cors(cors -> cors.configurationSource(corsConfigurationSource()));
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/healthz", "/api/v1/csrf",
                        "/api/v1/auth/config",
                        "/api/v1/auth/login", "/api/v1/auth/register",
                        "/api/v1/auth/password/forgot", "/api/v1/auth/password/reset",
                        "/api/v1/auth/email/confirm",
                        "/api/v1/auth/mfa/enrollment/setup",
                        "/api/v1/auth/mfa/enrollment/complete",
                        "/api/v1/auth/passkey/options", "/api/v1/auth/passkey/login",
                        "/api/v1/auth/providers",
                        "/api/v1/auth/*/start", "/api/v1/auth/*/callback",
                        "/api/v1/avatars/**", "/error").permitAll()
                .requestMatchers("/api/v1/oauth-scopes").authenticated()
                .requestMatchers("/api/v1/developer/**")
                .hasAnyRole("OWNER", "ADMIN", "DEVELOPER")
                .requestMatchers("/api/v1/admin/**").hasAnyRole("OWNER", "ADMIN")
                .requestMatchers("/api/**", "/oauth2/consent", "/oauth2/consent/**",
                        "/oauth2/device-consent").authenticated()
                .anyRequest().permitAll());

        http.csrf(csrf -> csrf
                .csrfTokenRepository(csrfTokenRepository)
                .csrfTokenRequestHandler(csrfTokenRequestHandler));

        http.headers(headers -> {
            headers.contentSecurityPolicy(csp -> csp.policyDirectives(CSP));
            headers.frameOptions(frame -> frame.deny());
            headers.referrerPolicy(referrer ->
                    referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
            headers.cacheControl(cacheControl -> cacheControl.disable());
            headers.addHeaderWriter(new StaticHeadersWriter(
                    "Permissions-Policy", "camera=(), microphone=(), geolocation=()"));
            headers.addHeaderWriter(new StaticHeadersWriter(
                    "X-Content-Type-Options", "nosniff"));
            if (properties.cookieSecure()) {
                headers.httpStrictTransportSecurity(hsts -> hsts
                        .includeSubDomains(true)
                        .maxAgeInSeconds(31_536_000));
            }
        });

        http.sessionManagement(session ->
                session.sessionFixation(fixation -> fixation.migrateSession()));

        http.exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(new ApiAuthenticationEntryPoint(objectMapper))
                .accessDeniedHandler(new ApiAccessDeniedHandler(objectMapper)));

        http.formLogin(AbstractHttpConfigurer::disable);
        http.httpBasic(AbstractHttpConfigurer::disable);
        http.logout(AbstractHttpConfigurer::disable);

        http.addFilterBefore(absoluteSessionTimeoutFilter, SecurityContextHolderFilter.class);
        http.addFilterBefore(noStoreFilter, SecurityContextHolderFilter.class);
        http.addFilterBefore(stepUpAuthorizationFilter, org.springframework.security.web.access.intercept.AuthorizationFilter.class);
        http.addFilterBefore(passwordChangeRequiredFilter, AuthorizationFilter.class);
        return http.build();
    }

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
        repository.setHeaderName("X-CSRF-TOKEN");
        repository.setParameterName("_csrf");
        repository.setSessionAttributeName(CsrfSession.ATTRIBUTE);
        return repository;
    }

    @Bean
    CsrfTokenRequestHandler csrfTokenRequestHandler() {
        return new CsrfTokenRequestAttributeHandler();
    }

    @Bean
    AbsoluteSessionTimeoutFilter absoluteSessionTimeoutFilter() {
        return new AbsoluteSessionTimeoutFilter(properties);
    }

    @Bean
    NoStoreFilter noStoreFilter() {
        return new NoStoreFilter();
    }

    /**
     * The SPA is served from its own origin (frontend/backend separation).
     * Only /api/** gets CORS, with an explicit origin whitelist and
     * credentials enabled; unknown origins are refused.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(properties.corsAllowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-CSRF-TOKEN",
                "X-Requested-With", "Idempotency-Key"));
        config.setExposedHeaders(List.of("X-CSRF-TOKEN"));
        config.setAllowCredentials(true);
        config.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}

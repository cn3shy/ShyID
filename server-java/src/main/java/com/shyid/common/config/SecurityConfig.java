package com.shyid.common.config;

import com.shyid.common.security.AbsoluteSessionTimeoutFilter;
import com.shyid.common.security.ApiAccessDeniedHandler;
import com.shyid.common.security.ApiAuthenticationEntryPoint;
import com.shyid.common.security.CsrfSession;
import com.shyid.common.security.NoStoreFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline'",
            "img-src 'self' data: https:",
            "connect-src 'self'",
            "frame-ancestors 'none'",
            "base-uri 'self'",
            "form-action 'self'"
    );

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
                                            NoStoreFilter noStoreFilter,
                                            RequestCache requestCache) throws Exception {
        http.requestCache(cache -> cache.requestCache(requestCache));
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/healthz", "/api/v1/csrf",
                        "/api/v1/auth/login", "/api/v1/auth/register",
                        "/api/v1/auth/providers", "/api/v1/docks/**",
                        "/badges/**", "/error").permitAll()
                .requestMatchers("/api/v1/admin/**").hasAnyRole("OWNER", "ADMIN")
                .requestMatchers("/api/**", "/oauth2/consent").authenticated()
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
}

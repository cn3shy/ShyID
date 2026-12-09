package com.shyid.common.config;

import com.shyid.auth.security.ShyIdAuthenticationProvider;
import com.shyid.auth.throttle.LoginThrottleService;
import com.shyid.user.service.UserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;

@Configuration
public class AuthConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        Argon2PasswordEncoder argon2 = new Argon2PasswordEncoder(16, 32, 1, 16_384, 2);
        DelegatingPasswordEncoder delegating = new DelegatingPasswordEncoder(
                "argon2", Map.of("argon2", argon2, "bcrypt", new BCryptPasswordEncoder()));
        // Existing hashes were created before the {argon2} prefix existed.
        delegating.setDefaultPasswordEncoderForMatches(argon2);
        return delegating;
    }

    @Bean
    AuthenticationProvider authenticationProvider(UserService userService,
                                                 PasswordEncoder passwordEncoder,
                                                 LoginThrottleService throttleService) {
        return new ShyIdAuthenticationProvider(userService, passwordEncoder, throttleService);
    }

    @Bean
    AuthenticationManager authenticationManager(AuthenticationProvider authenticationProvider) {
        return new ProviderManager(authenticationProvider);
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    RequestCache requestCache() {
        HttpSessionRequestCache cache = new HttpSessionRequestCache();
        // API 401s must not overwrite the OIDC authorization request saved by a
        // browser navigation. Only SPA/OIDC navigation is replayed after login.
        cache.setRequestMatcher(request -> !request.getRequestURI().startsWith("/api/")
                && !request.getRequestURI().startsWith("/internal/"));
        return cache;
    }
}

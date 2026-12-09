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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

@Configuration
public class AuthConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 16_384, 2);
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
}

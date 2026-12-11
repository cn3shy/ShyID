package com.shyid.common.config;

import com.shyid.common.security.ApiAccessDeniedHandler;
import com.shyid.common.security.ApiAuthenticationEntryPoint;
import com.shyid.common.security.NoStoreFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextPersistenceFilter;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;

/**
 * Internal API chain (S2). Authentication is client-credentials access tokens
 * only: signature verified against this server's JWKS, issuer checked locally,
 * every token must carry the app_id claim, and scopes map to SCOPE_*
 * authorities enforced per route. Stateless, CSRF disabled (no cookies), no
 * browser CORS.
 */
@Configuration
@EnableWebSecurity
public class InternalApiSecurityConfig {

    @Bean
    @Order(1)
    SecurityFilterChain internalApiSecurity(HttpSecurity http,
                                            ShyIdProperties properties,
                                            ObjectMapper objectMapper) throws Exception {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(
                        properties.issuer() + "/oauth2/jwks")
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));

        JwtGrantedAuthoritiesConverter scopeConverter = new JwtGrantedAuthoritiesConverter();
        JwtAuthenticationConverter authenticationConverter = new JwtAuthenticationConverter();
        authenticationConverter.setPrincipalClaimName("sub");
        authenticationConverter.setJwtGrantedAuthoritiesConverter(jwt -> {
            if (jwt.getClaim("app_id") == null) {
                // Tokens without app_id are refused outright (design 4.4).
                throw new InvalidBearerTokenException("missing app_id claim");
            }
            return new ArrayList<>(scopeConverter.convert(jwt));
        });

        http.securityMatcher("/internal/v1/**");
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/internal/v1/users/*")
                .hasAuthority("SCOPE_internal.user.read")
                .requestMatchers(HttpMethod.GET, "/internal/v1/apps/*/members/*")
                .hasAuthority("SCOPE_internal.app.read")
                .requestMatchers("/internal/v1/usage/events", "/internal/v1/usage/events/batch")
                .hasAuthority("SCOPE_internal.usage.write")
                .requestMatchers(HttpMethod.GET, "/internal/v1/usage/summary")
                .hasAuthority("SCOPE_internal.usage.read")
                .requestMatchers(HttpMethod.POST, "/internal/v1/points/award")
                .hasAuthority("SCOPE_internal.points.award")
                .requestMatchers(HttpMethod.POST, "/internal/v1/points/spend")
                .hasAuthority("SCOPE_internal.points.spend")
                .requestMatchers(HttpMethod.POST, "/internal/v1/points/refund")
                .hasAuthority("SCOPE_internal.points.refund")
                .requestMatchers(HttpMethod.GET, "/internal/v1/points/balance/*")
                .hasAuthority("SCOPE_internal.points.read")
                .requestMatchers(HttpMethod.GET, "/internal/v1/vip/*")
                .hasAuthority("SCOPE_internal.vip.read")
                .anyRequest().denyAll());
        http.oauth2ResourceServer(resourceServer -> resourceServer
                .jwt(jwt -> jwt.decoder(decoder)
                        .jwtAuthenticationConverter(authenticationConverter)));
        http.csrf(AbstractHttpConfigurer::disable);
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(new ApiAuthenticationEntryPoint(objectMapper))
                .accessDeniedHandler(new ApiAccessDeniedHandler(objectMapper)));
        // Matches the API no-store policy from the browser chain.
        http.addFilterBefore(new NoStoreFilter(), SecurityContextPersistenceFilter.class);
        return http.build();
    }
}

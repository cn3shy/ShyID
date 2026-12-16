package com.shyid.auth.oidc;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.auth.oidc.OidcClaimsService;
import com.shyid.auth.oidc.IdentityScopeAuthorizationValidator;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationProvider;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2ErrorAuthenticationFailureHandler;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

import javax.sql.DataSource;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Minimal OAuth2 Authorization Server wiring for S1-M1-03. The register-client
 * admin flow, token customizer, consent page, refresh-family detection and
 * disabled-client enforcement are extended in S1-M2.
 */
@Configuration
@EnableWebSecurity
public class AuthorizationServerConfig {

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain authorizationServerSecurityFilterChain(
            HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
            RequestCache requestCache, ShyIdProperties properties,
            IdentityScopeAuthorizationValidator identityScopeAuthorizationValidator,
            OidcClaimsService oidcClaimsService) throws Exception {
        OAuth2AuthorizationServerConfigurer authorizationServerConfigurer =
                new OAuth2AuthorizationServerConfigurer();
        http.securityMatcher(authorizationServerConfigurer.getEndpointsMatcher())
                .with(authorizationServerConfigurer, authorizationServer -> authorizationServer
                        .oidc(oidc -> oidc.userInfoEndpoint(userInfo -> userInfo
                                .userInfoMapper(oidcClaimsService.userInfoMapper())))
                        .authorizationEndpoint(endpoint -> endpoint.consentPage("/oauth2/consent")
                                .authenticationProvider(identityScopeAuthorizationValidator)
                                .errorResponseHandler((request, response, exception) -> {
                                    if (exception instanceof OAuth2AuthenticationException authError
                                            && "identity_not_in_scope".equals(authError.getError().getErrorCode())
                                            && request.getParameter("client_id") != null) {
                                        String scopes = request.getParameterValues("scope") == null
                                                ? "" : String.join(" ", request.getParameterValues("scope"));
                                        StringBuilder target = new StringBuilder("/oauth2/consent?")
                                                .append("client_id=").append(encode(request.getParameter("client_id")))
                                                .append("&state=").append(encode(request.getParameter("state")))
                                                .append("&scope=").append(encode(scopes))
                                                .append("&auth_error=").append(encode(
                                                        authError.getError().getDescription()));
                                        response.sendRedirect(target.toString());
                                        return;
                                    }
                                    new OAuth2ErrorAuthenticationFailureHandler()
                                            .onAuthenticationFailure(request, response, exception);
                                })));
        http.csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository));
        http.requestCache(cache -> cache.requestCache(requestCache));
        http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated());
        http.exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                new com.shyid.common.security.WebLoginEntryPoint(
                        properties.webBaseUrl(), requestCache),
                new MediaTypeRequestMatcher(MediaType.TEXT_HTML)));
        return http.build();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    @Bean
    org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer<
            org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext>
    jwtTokenCustomizer(OidcClaimsService oidcClaimsService) {
        return oidcClaimsService.tokenCustomizer();
    }

    @Bean
    RegisteredClientRepository registeredClientRepository(DataSource dataSource) {
        return new JdbcRegisteredClientRepository(new JdbcTemplate(dataSource));
    }

    @Bean
    OAuth2AuthorizationService authorizationService(DataSource dataSource,
                                                     RegisteredClientRepository registeredClientRepository,
                                                     AuditService auditService) {
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        return new RefreshTokenFamilyAuthorizationService(
                new JdbcOAuth2AuthorizationService(jdbcTemplate, registeredClientRepository),
                jdbcTemplate, auditService);
    }

    @Bean
    OAuth2AuthorizationConsentService authorizationConsentService(DataSource dataSource,
                                                                   RegisteredClientRepository registeredClientRepository) {
        return new JdbcOAuth2AuthorizationConsentService(new JdbcTemplate(dataSource), registeredClientRepository);
    }

    @Bean
    OAuth2AuthorizationCodeRequestAuthenticationProvider authorizationCodeRequestAuthenticationProvider(
            RegisteredClientRepository registeredClientRepository,
            OAuth2AuthorizationService authorizationService,
            OAuth2AuthorizationConsentService authorizationConsentService) {
        return new OAuth2AuthorizationCodeRequestAuthenticationProvider(
                registeredClientRepository, authorizationService, authorizationConsentService);
    }

    @Bean
    OAuth2AuthorizationConsentAuthenticationProvider authorizationConsentAuthenticationProvider(
            RegisteredClientRepository registeredClientRepository,
            OAuth2AuthorizationService authorizationService,
            OAuth2AuthorizationConsentService authorizationConsentService) {
        return new OAuth2AuthorizationConsentAuthenticationProvider(
                registeredClientRepository, authorizationService, authorizationConsentService);
    }

    @Bean
    AuthorizationServerSettings authorizationServerSettings(ShyIdProperties properties) {
        return AuthorizationServerSettings.builder()
                .issuer(properties.issuer())
                .build();
    }

    @Bean
    JWKSource<SecurityContext> jwkSource() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        RSAKey rsaKey = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey((RSAPrivateKey) keyPair.getPrivate())
                .keyID(UUID.randomUUID().toString())
                .build();
        JWKSet jwkSet = new JWKSet(rsaKey);
        return (jwkSelector, context) -> jwkSelector.select(jwkSet);
    }
}

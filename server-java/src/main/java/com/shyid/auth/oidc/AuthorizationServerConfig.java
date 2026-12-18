package com.shyid.auth.oidc;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppClientSecretMapper;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.auth.oidc.OidcClaimsService;
import com.shyid.auth.oidc.IdentityScopeAuthorizationValidator;
import com.shyid.auth.security.ShyIdAuthenticationDetails;
import com.shyid.auth.service.UnifiedOidcLogoutHandler;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.security.StepUpAuthorizationFilter;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.jackson.SecurityJacksonModules;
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
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.oidc.web.authentication.OidcLogoutAuthenticationSuccessHandler;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2ErrorAuthenticationFailureHandler;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.CompositeLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

import javax.sql.DataSource;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Minimal OAuth2 Authorization Server wiring for S1-M1-03. The register-client
 * admin flow, token customizer, consent page, refresh-family detection and
 * disabled-client enforcement are extended in S1-M2.
 */
@Configuration
@EnableWebSecurity
public class AuthorizationServerConfig {

    private static final Log LOGGER = LogFactory.getLog(AuthorizationServerConfig.class);
    private static final String CONSENT_STATE_EXPIRED_PAGE = """
            <!doctype html>
            <html lang="zh-CN">
            <head><meta charset="utf-8"><title>停靠请求已失效 · ShyID</title></head>
            <body>
              <h1>停靠请求已失效</h1>
              <p>此次停靠授权已经完成或过期，请关闭此页面并返回应用重新发起停靠。</p>
            </body>
            </html>
            """;

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain authorizationServerSecurityFilterChain(
            HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
            RequestCache requestCache, ShyIdProperties properties,
            IdentityScopeAuthorizationValidator identityScopeAuthorizationValidator,
            OidcClaimsService oidcClaimsService,
            AuthorizationServerSettings authorizationServerSettings,
            RegisteredClientRepository registeredClientRepository,
            OAuth2AuthorizationService authorizationService,
            AppClientSecretMapper appClientSecretMapper,
            StepUpAuthorizationFilter stepUpAuthorizationFilter,
            OidcLogoutAuthenticationSuccessHandler oidcLogoutSuccessHandler,
            OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator) throws Exception {
        PublicClientRefreshAuthenticationConverter publicClientRefreshAuthenticationConverter =
                new PublicClientRefreshAuthenticationConverter(authorizationServerSettings);
        PublicClientRefreshAuthenticationProvider publicClientRefreshAuthenticationProvider =
                new PublicClientRefreshAuthenticationProvider(registeredClientRepository);
        GraceClientSecretAuthenticationProvider graceClientSecretAuthenticationProvider =
                new GraceClientSecretAuthenticationProvider(registeredClientRepository,
                        authorizationService,
                        appClientSecretMapper,
                        PasswordEncoderFactories.createDelegatingPasswordEncoder());
        OAuth2AuthorizationServerConfigurer authorizationServerConfigurer =
                new OAuth2AuthorizationServerConfigurer();
        http.securityMatcher(authorizationServerConfigurer.getEndpointsMatcher())
                .with(authorizationServerConfigurer, authorizationServer -> authorizationServer
                        .tokenGenerator(tokenGenerator)
                        .clientAuthentication(clientAuthentication -> clientAuthentication
                                .authenticationConverters(converters ->
                                        converters.add(publicClientRefreshAuthenticationConverter))
                                .authenticationProviders(providers ->
                                        providers.add(0, graceClientSecretAuthenticationProvider))
                                .authenticationProvider(publicClientRefreshAuthenticationProvider))
                        .authorizationServerMetadataEndpoint(metadata -> metadata
                                .authorizationServerMetadataCustomizer(builder -> {
                                    builder.tokenEndpointAuthenticationMethod(
                                            ClientAuthenticationMethod.NONE.getValue());
                                    builder.tokenRevocationEndpointAuthenticationMethod(
                                            ClientAuthenticationMethod.NONE.getValue());
                                    builder.claim("acr_values_supported", List.of(
                                            StepUpAuthorizationFilter.ACR_SINGLE_FACTOR,
                                            StepUpAuthorizationFilter.ACR_MFA,
                                            StepUpAuthorizationFilter.ACR_PHISHING_RESISTANT));
                                    OAuthScopeCatalog.definitions().forEach(scope -> builder.scope(scope.code()));
                                }))
                        .oidc(oidc -> oidc
                                .providerConfigurationEndpoint(endpoint -> endpoint
                                        .providerConfigurationCustomizer(builder -> {
                                            builder.tokenEndpointAuthenticationMethod(
                                                    ClientAuthenticationMethod.NONE.getValue());
                                            builder.tokenRevocationEndpointAuthenticationMethod(
                                                    ClientAuthenticationMethod.NONE.getValue());
                                            builder.claim("acr_values_supported", List.of(
                                                    StepUpAuthorizationFilter.ACR_SINGLE_FACTOR,
                                                    StepUpAuthorizationFilter.ACR_MFA,
                                                    StepUpAuthorizationFilter.ACR_PHISHING_RESISTANT));
                                            OAuthScopeCatalog.definitions().stream()
                                                    .map(OAuthScopeCatalog.ScopeDefinition::code)
                                                    .filter(code -> !"openid".equals(code))
                                                    .forEach(builder::scope);
                                        }))
                                .userInfoEndpoint(userInfo -> userInfo
                                        .userInfoMapper(oidcClaimsService.userInfoMapper()))
                                .logoutEndpoint(logout -> logout
                                        .logoutResponseHandler(oidcLogoutSuccessHandler)))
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
                                                        authError.getError().getErrorCode()));
                                        response.sendRedirect(target.toString());
                                        return;
                                    }
                                    if ("POST".equalsIgnoreCase(request.getMethod())
                                            && exception instanceof OAuth2AuthenticationException authError
                                            && "invalid_request".equals(authError.getError().getErrorCode())
                                            && "OAuth 2.0 Parameter: state".equals(
                                                    authError.getError().getDescription())) {
                                        response.setStatus(400);
                                        response.setContentType("text/html;charset=UTF-8");
                                        response.setHeader("Cache-Control", "no-store");
                                        response.setHeader("Content-Security-Policy", "default-src 'none'");
                                        response.getWriter().write(CONSENT_STATE_EXPIRED_PAGE);
                                        return;
                                    }
                                    new OAuth2ErrorAuthenticationFailureHandler()
                                            .onAuthenticationFailure(request, response, exception);
                                }))
                        .deviceAuthorizationEndpoint(endpoint ->
                                endpoint.verificationUri(properties.webBaseUrl() + "/device"))
                        .deviceVerificationEndpoint(endpoint ->
                                endpoint.consentPage("/oauth2/device-consent")));
        http.csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository));
        http.requestCache(cache -> cache.requestCache(requestCache));
        http.addFilterBefore(stepUpAuthorizationFilter, AuthorizationFilter.class);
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
    OAuth2TokenCustomizer<JwtEncodingContext> jwtTokenCustomizer(OidcClaimsService oidcClaimsService) {
        return oidcClaimsService.tokenCustomizer();
    }

    @Bean
    OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator(
            JwtEncoder jwtEncoder, OidcClaimsService oidcClaimsService) {
        JwtGenerator jwtGenerator = new JwtGenerator(jwtEncoder);
        jwtGenerator.setJwtCustomizer(
                ShyIdTokenCustomizers.jwtCustomizer(oidcClaimsService.tokenCustomizer()));
        OAuth2AccessTokenGenerator accessTokenGenerator = new OAuth2AccessTokenGenerator();
        accessTokenGenerator.setAccessTokenCustomizer(ShyIdTokenCustomizers.accessTokenCustomizer());
        return new DelegatingOAuth2TokenGenerator(
                jwtGenerator, accessTokenGenerator, new PublicClientRefreshTokenGenerator());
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
        JdbcOAuth2AuthorizationService delegate =
                new JdbcOAuth2AuthorizationService(jdbcTemplate, registeredClientRepository);
        delegate.setAuthorizationRowMapper(
                new JdbcOAuth2AuthorizationService.JsonMapperOAuth2AuthorizationRowMapper(
                        registeredClientRepository, authorizationJsonMapper()));
        return new RefreshTokenFamilyAuthorizationService(
                delegate, jdbcTemplate, auditService);
    }

    private static JsonMapper authorizationJsonMapper() {
        BasicPolymorphicTypeValidator.Builder typeValidator =
                BasicPolymorphicTypeValidator.builder()
                        .allowIfSubType(ShyIdAuthenticationDetails.class)
                        .allowIfSubType(Long.class)
                        .allowIfSubType(Pattern.compile(
                                "^java\\.util\\.ImmutableCollections\\$List(12|N)$"));
        List<JacksonModule> modules = SecurityJacksonModules.getModules(
                JdbcOAuth2AuthorizationService.class.getClassLoader(), typeValidator);
        return JsonMapper.builder()
                .addModules(modules)
                .build();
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
    JWKSource<SecurityContext> jwkSource(ShyIdProperties properties) throws Exception {
        SigningKeyLoader.LoadedKeySet loaded = SigningKeyLoader.loadSet(
                properties.jwtPrivateKey(), properties.jwtPrivateKeyPath(),
                properties.jwtKeyDirectory(), properties.jwtKeyId());
        if (!loaded.persistent()) {
            LOGGER.warn("未配置持久化 JWT 签名密钥，本次启动使用临时 RSA 密钥；"
                    + "重启后旧 Token 将无法验签。请配置 SHYID_JWT_PRIVATE_KEY_PATH。");
        }
        LOGGER.info("JWT 当前签名密钥为 " + loaded.active().getKeyID()
                + "，JWKS 共发布 " + loaded.keys().size() + " 把公钥");
        List<JWK> keys = loaded.keys().stream().map(key -> (JWK) key).toList();
        JWKSet jwkSet = new JWKSet(keys);
        return (jwkSelector, context) -> jwkSelector.select(jwkSet);
    }

    @Bean
    JwtEncoder jwtEncoder(JWKSource<SecurityContext> jwkSource) {
        return new NimbusJwtEncoder(jwkSource);
    }

    @Bean
    OidcLogoutAuthenticationSuccessHandler oidcLogoutSuccessHandler(
            UnifiedOidcLogoutHandler unifiedOidcLogoutHandler) {
        OidcLogoutAuthenticationSuccessHandler handler =
                new OidcLogoutAuthenticationSuccessHandler();
        handler.setLogoutHandler(new CompositeLogoutHandler(
                unifiedOidcLogoutHandler, new SecurityContextLogoutHandler()));
        return handler;
    }
}

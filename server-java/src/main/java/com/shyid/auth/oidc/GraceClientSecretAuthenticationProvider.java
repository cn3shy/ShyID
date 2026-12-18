package com.shyid.auth.oidc;

import com.shyid.app.mapper.AppClientSecretMapper;
import com.shyid.app.model.AppClientSecret;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.ClientSecretAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Accepts the previous client secret only inside its configured grace window.
 * Current secrets stay on the framework provider so its PKCE and error
 * handling remain unchanged.
 */
public class GraceClientSecretAuthenticationProvider implements AuthenticationProvider {

    private final RegisteredClientRepository registeredClientRepository;
    private final OAuth2AuthorizationService authorizationService;
    private final AppClientSecretMapper secretMapper;
    private final PasswordEncoder passwordEncoder;
    private final ClientSecretAuthenticationProvider delegate;

    public GraceClientSecretAuthenticationProvider(RegisteredClientRepository registeredClientRepository,
                                                   OAuth2AuthorizationService authorizationService,
                                                   AppClientSecretMapper secretMapper,
                                                   PasswordEncoder passwordEncoder) {
        this.registeredClientRepository = registeredClientRepository;
        this.authorizationService = authorizationService;
        this.secretMapper = secretMapper;
        this.passwordEncoder = passwordEncoder;
        this.delegate = new ClientSecretAuthenticationProvider(
                registeredClientRepository, authorizationService);
        this.delegate.setPasswordEncoder(passwordEncoder);
    }

    @Override
    public Authentication authenticate(Authentication authentication)
            throws AuthenticationException {
        if (!(authentication instanceof OAuth2ClientAuthenticationToken clientAuth)
                || !ClientAuthenticationMethod.CLIENT_SECRET_BASIC.equals(
                clientAuth.getClientAuthenticationMethod())
                || !(clientAuth.getCredentials() instanceof String secret)) {
            return delegate.authenticate(authentication);
        }
        RegisteredClient client = registeredClientRepository.findByClientId(
                String.valueOf(clientAuth.getPrincipal()));
        if (client == null || client.getClientSecret() == null
                || passwordEncoder.matches(secret, client.getClientSecret())) {
            return delegate.authenticate(authentication);
        }
        List<AppClientSecret> graceSecrets = secretMapper
                .findUsable(client.getClientId(), Instant.now()).stream()
                .filter(item -> "GRACE".equals(item.status))
                .toList();
        boolean matchesGrace = graceSecrets.stream()
                .anyMatch(item -> passwordEncoder.matches(secret, item.secretHash));
        if (!matchesGrace) {
            return delegate.authenticate(authentication);
        }
        validatePkce(client, clientAuth);
        return new OAuth2ClientAuthenticationToken(client,
                ClientAuthenticationMethod.CLIENT_SECRET_BASIC, secret);
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return OAuth2ClientAuthenticationToken.class.isAssignableFrom(authentication);
    }

    private void validatePkce(RegisteredClient client,
                              OAuth2ClientAuthenticationToken clientAuth) {
        Map<String, Object> parameters = clientAuth.getAdditionalParameters();
        Object codeValue = parameters.get(OAuth2ParameterNames.CODE);
        if (codeValue == null) {
            return;
        }
        OAuth2Authorization authorization = authorizationService.findByToken(
                String.valueOf(codeValue), new OAuth2TokenType("code"));
        if (authorization == null
                || !AuthorizationGrantType.AUTHORIZATION_CODE.equals(
                authorization.getAuthorizationGrantType())) {
            throw invalidGrant("Authorization code is invalid or expired.");
        }
        OAuth2AuthorizationRequest request = authorization.getAttribute(
                OAuth2AuthorizationRequest.class.getName());
        if (request == null) {
            throw invalidGrant("Authorization code is invalid or expired.");
        }
        String challenge = request == null ? null : (String) request
                .getAdditionalParameters().get("code_challenge");
        if (challenge == null || challenge.isBlank()) {
            if (client.getClientSettings().isRequireProofKey()) {
                throw invalidGrant("code_challenge is required.");
            }
            return;
        }
        String method = request.getAdditionalParameters().get("code_challenge_method")
                instanceof String value ? value : "plain";
        String verifier = parameters.get("code_verifier") instanceof String value
                ? value : null;
        if (verifier == null || !"S256".equals(method)) {
            throw invalidGrant("code_verifier is invalid.");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            String calculated = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(digest);
            if (!MessageDigest.isEqual(calculated.getBytes(StandardCharsets.US_ASCII),
                    challenge.getBytes(StandardCharsets.US_ASCII))) {
                throw invalidGrant("code_verifier is invalid.");
            }
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private OAuth2AuthenticationException invalidGrant(String description) {
        return new OAuth2AuthenticationException(
                new OAuth2Error("invalid_grant", description, null));
    }
}

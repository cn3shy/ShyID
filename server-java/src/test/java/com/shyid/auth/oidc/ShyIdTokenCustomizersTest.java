package com.shyid.auth.oidc;

import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.token.DefaultOAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShyIdTokenCustomizersTest {

    private static final Instant NOW = Instant.parse("2026-12-16T00:00:00Z");

    @Test
    void composesDefaultClaimsWithExistingShyIdCustomizer() {
        RegisteredClient client = client();
        JwtClaimsSet.Builder claimsBuilder = JwtClaimsSet.builder();
        JwtEncodingContext context = JwtEncodingContext.with(
                        JwsHeader.with(SignatureAlgorithm.RS256), claimsBuilder)
                .registeredClient(client)
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .build();

        ShyIdTokenCustomizers.jwtCustomizer(
                        encodingContext -> encodingContext.getClaims().claim("app_id", "demo"))
                .customize(context);

        assertThat(claimsBuilder.build().getClaimAsString("app_id")).isEqualTo("demo");
    }

    @Test
    void addsDpopConfirmationClaimForAccessToken() throws Exception {
        RSAKey rsaKey = rsaKey();
        Jwt dpopProof = Jwt.withTokenValue("dpop-proof")
                .header("alg", SignatureAlgorithm.RS256.getName())
                .header("jwk", rsaKey.toPublicJWK().toJSONObject())
                .claim("jti", "proof-id")
                .issuedAt(NOW)
                .expiresAt(NOW.plusSeconds(60))
                .build();
        DefaultOAuth2TokenContext context = DefaultOAuth2TokenContext.builder()
                .registeredClient(client())
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .put(OAuth2TokenContext.DPOP_PROOF_KEY, dpopProof)
                .build();
        Map<String, Object> claims = new HashMap<>();

        ShyIdTokenCustomizers.customize(context, claims);

        assertThat(claims).containsKey("cnf");
        @SuppressWarnings("unchecked")
        Map<String, Object> cnf = (Map<String, Object>) claims.get("cnf");
        assertThat(cnf).containsEntry("jkt", rsaKey.computeThumbprint().toString());
    }

    @Test
    void doesNotAddConfirmationClaimWithoutDpopProof() {
        DefaultOAuth2TokenContext context = DefaultOAuth2TokenContext.builder()
                .registeredClient(client())
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .build();
        Map<String, Object> claims = new HashMap<>();

        ShyIdTokenCustomizers.customize(context, claims);

        assertThat(claims).doesNotContainKey("cnf");
    }

    private RegisteredClient client() {
        return RegisteredClient.withId("registered-id")
                .clientId("public-client")
                .clientName("Desktop client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://127.0.0.1/callback")
                .scope("openid")
                .build();
    }

    private RSAKey rsaKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        return new RSAKey.Builder((RSAPublicKey) keyPair.getPublic()).build();
    }
}

package com.shyid.auth.oidc;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Local-only smoke client for S1-M1-03. Admin-managed clients replace this in
 * S1-M2; never enable this bootstrap in production.
 */
@Component
@Profile("local")
public class DevOAuth2ClientBootstrap implements ApplicationRunner {

    private static final String CLIENT_ID = "shyid-demo";
    private static final String CLIENT_SECRET = "demo-secret";

    private final RegisteredClientRepository registeredClientRepository;
    private final AppMapper appMapper;
    private final AppClientMapper appClientMapper;

    public DevOAuth2ClientBootstrap(RegisteredClientRepository registeredClientRepository,
                                    AppMapper appMapper,
                                    AppClientMapper appClientMapper) {
        this.registeredClientRepository = registeredClientRepository;
        this.appMapper = appMapper;
        this.appClientMapper = appClientMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        Instant now = Instant.now();
        if (appMapper.selectById("demo") == null) {
            App app = new App();
            app.id = "demo";
            app.dockNo = "SHY-DEMO0001";
            app.name = "ShyID Demo";
            app.description = "Local-only OIDC test client";
            app.type = "FIRST_PARTY";
            app.status = "ACTIVE";
            app.settings = "{}";
            app.createdAt = now;
            app.updatedAt = now;
            appMapper.insert(app);
        }
        if (appClientMapper.findByClientId(CLIENT_ID) == null) {
            AppClient mapping = new AppClient();
            mapping.appId = "demo";
            mapping.clientId = CLIENT_ID;
            mapping.kind = "WEB";
            mapping.enabled = true;
            mapping.createdAt = now;
            appClientMapper.insert(mapping);
        }

        if (registeredClientRepository.findByClientId(CLIENT_ID) != null) {
            return;
        }
        RegisteredClient client = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(CLIENT_ID)
                .clientSecret(PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(CLIENT_SECRET))
                .clientName("ShyID Demo")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri("http://localhost:3000/callback")
                .scope(OidcScopes.OPENID)
                .scope(OidcScopes.PROFILE)
                .scope(OidcScopes.EMAIL)
                .clientSettings(ClientSettings.builder()
                        .requireAuthorizationConsent(true)
                        .requireProofKey(false)
                        .build())
                .tokenSettings(TokenSettings.builder()
                        .reuseRefreshTokens(false)
                        .authorizationCodeTimeToLive(Duration.ofSeconds(60))
                        .accessTokenTimeToLive(Duration.ofMinutes(15))
                        .refreshTokenTimeToLive(Duration.ofDays(30))
                        .build())
                .build();
        registeredClientRepository.save(client);
    }
}

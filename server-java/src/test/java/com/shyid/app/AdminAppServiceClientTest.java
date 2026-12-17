package com.shyid.app;

import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.model.App;
import com.shyid.app.service.AdminAppService;
import com.shyid.app.service.AppJoinRequestService;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminAppServiceClientTest {

    private final AppMapper appMapper = mock(AppMapper.class);
    private final AppClientMapper appClientMapper = mock(AppClientMapper.class);
    private final UserConsentMapper userConsentMapper = mock(UserConsentMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final RegisteredClientRepository registeredClientRepository =
            mock(RegisteredClientRepository.class);
    private final AuditService auditService = mock(AuditService.class);
    private final AdminAppService service = new AdminAppService(
            appMapper, appClientMapper, userConsentMapper, userMapper,
            registeredClientRepository, auditService, mock(AppJoinRequestService.class));

    @BeforeEach
    void setUp() {
        App app = new App();
        app.id = "demo";
        app.name = "Demo";
        app.status = "ACTIVE";
        when(appMapper.selectById("demo")).thenReturn(app);
        when(registeredClientRepository.findByClientId(anyString())).thenReturn(null);
    }

    @Test
    void publicClientIsPkcePublicClientWithRefreshToken() {
        ClientResponse response = service.createClient("demo", new CreateClientRequest(
                "Desktop client", "PUBLIC",
                List.of("http://127.0.0.1/callback"), List.of("openid")), "owner");
        RegisteredClient client = savedClient();

        assertThat(response.clientSecret()).isNull();
        assertThat(client.getClientSecret()).isNull();
        assertThat(client.getClientAuthenticationMethods())
                .containsExactly(ClientAuthenticationMethod.NONE);
        assertThat(client.getAuthorizationGrantTypes())
                .containsExactlyInAnyOrder(AuthorizationGrantType.AUTHORIZATION_CODE,
                        AuthorizationGrantType.REFRESH_TOKEN);
        assertThat(client.getClientSettings().isRequireProofKey()).isTrue();
        assertThat(client.getRedirectUris()).containsExactly("http://127.0.0.1/callback");
    }

    @Test
    void webClientCreationRemainsUnchanged() {
        ClientResponse response = service.createClient("demo", new CreateClientRequest(
                "Web client", "WEB",
                List.of("http://localhost:3000/callback"), List.of("openid")), "owner");
        RegisteredClient client = savedClient();

        assertThat(response.clientSecret()).isNotBlank();
        assertThat(client.getClientSecret()).isNotBlank();
        assertThat(client.getClientAuthenticationMethods())
                .containsExactly(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        assertThat(client.getAuthorizationGrantTypes())
                .containsExactlyInAnyOrder(AuthorizationGrantType.AUTHORIZATION_CODE,
                        AuthorizationGrantType.REFRESH_TOKEN);
        assertThat(client.getClientSettings().isRequireProofKey()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://127.0.0.1/callback",
            "http://127.0.0.1:43123/callback",
            "http://[::1]:43123/callback",
            "http://localhost:3000/callback",
            "https://client.example.com/callback"
    })
    void publicClientAcceptsSecureOrLoopbackRedirects(String redirectUri) {
        service.createClient("demo", new CreateClientRequest(
                "Client", "PUBLIC", List.of(redirectUri), List.of("openid")), "owner");

        assertThat(savedClient().getRedirectUris()).containsExactly(redirectUri);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://client.example.com/callback",
            "http://127.0.0.1.evil.example/callback",
            "javascript:alert(1)",
            "http://127.0.0.1:65536/callback",
            "https://client.example.com/callback#fragment",
            "https://user:password@client.example.com/callback"
    })
    void publicClientRejectsUnsafeRedirects(String redirectUri) {
        assertThatThrownBy(() -> service.createClient("demo", new CreateClientRequest(
                "Client", "PUBLIC", List.of(redirectUri), List.of("openid")), "owner"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_redirect_uri"));
    }

    private RegisteredClient savedClient() {
        ArgumentCaptor<RegisteredClient> captor = ArgumentCaptor.forClass(RegisteredClient.class);
        verify(registeredClientRepository).save(captor.capture());
        return captor.getValue();
    }
}

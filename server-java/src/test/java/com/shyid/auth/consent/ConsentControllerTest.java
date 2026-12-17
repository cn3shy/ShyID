package com.shyid.auth.consent;

import com.shyid.app.service.AppJoinRequestService;
import com.shyid.common.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.ui.ExtendedModelMap;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConsentControllerTest {

    @Test
    void cspHashIsQuotedBase64UrlAndMatchesInlineScript() throws Exception {
        byte[] templateBytes = new ClassPathResource("templates/oauth2/consent.html")
                .getInputStream()
                .readAllBytes();
        String template = new String(templateBytes, StandardCharsets.UTF_8).replace("\r\n", "\n");
        Matcher matcher = Pattern.compile("<script>([\\s\\S]*?)</script>").matcher(template);
        assertThat(matcher.find()).isTrue();
        String inlineScript = matcher.group(1);
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(inlineScript.getBytes(StandardCharsets.UTF_8));
        String expectedSource = "'sha256-"
                + Base64.getUrlEncoder().withoutPadding().encodeToString(digest) + "'";

        assertThat(expectedSource).matches("'sha256-[A-Za-z0-9_-]+'");
        assertThat(ConsentController.consentScriptSource()).isEqualTo(expectedSource);

        String csp = ConsentController.consentContentSecurityPolicy(
                client("http://127.0.0.1/callback"));
        assertThat(csp).contains("script-src 'self' " + expectedSource);
    }

    @Test
    void allowsEphemeralPortsForIpv4LoopbackRedirects() {
        String csp = ConsentController.consentContentSecurityPolicy(
                client("http://127.0.0.1/callback"));

        assertThat(csp).contains(
                "form-action 'self' http://127.0.0.1 http://127.0.0.1:*");
    }

    @Test
    void allowsEphemeralPortsForIpv6AndLocalhostLoopbackRedirects() {
        String ipv6Csp = ConsentController.consentContentSecurityPolicy(
                client("http://[::1]/callback"));
        String localhostCsp = ConsentController.consentContentSecurityPolicy(
                client("http://localhost/callback"));

        assertThat(ipv6Csp).contains(
                "form-action 'self' http://[::1] http://[::1]:*");
        assertThat(localhostCsp).contains(
                "form-action 'self' http://localhost http://localhost:*");
    }

    @Test
    void doesNotAddWildcardPortForNonLoopbackRedirects() {
        String csp = ConsentController.consentContentSecurityPolicy(
                client("https://client.example/callback"));

        assertThat(csp).contains("form-action 'self' https://client.example");
        assertThat(csp).doesNotContain("https://client.example:*");
    }

    @Test
    void rendersJoinStateForIdentityScopeRejection() {
        RegisteredClientRepository clientRepository = mock(RegisteredClientRepository.class);
        ConsentPageService pageService = mock(ConsentPageService.class);
        CsrfTokenRepository csrfRepository = mock(CsrfTokenRepository.class);
        ConsentController controller =
                new ConsentController(clientRepository, pageService, csrfRepository);
        RegisteredClient client = client("https://client.example/callback");
        when(clientRepository.findByClientId("public-client")).thenReturn(client);
        when(pageService.findApp("public-client"))
                .thenReturn(new ConsentPageService.AppInfo("demo", "Demo", null, null));
        when(pageService.joinState("public-client", "user-1"))
                .thenReturn(new AppJoinRequestService.JoinState(
                        AppJoinRequestService.JoinAccessKind.AVAILABLE, null));
        CsrfToken csrf = mock(CsrfToken.class);
        when(csrf.getToken()).thenReturn("token");
        when(csrf.getParameterName()).thenReturn("_csrf");
        when(csrfRepository.loadToken(any(HttpServletRequest.class))).thenReturn(csrf);
        Authentication authentication = mock(Authentication.class);
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getName()).thenReturn("user-1");
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.consent("public-client", "state-1", "openid",
                "identity_not_in_scope", null, mock(HttpServletRequest.class),
                mock(HttpServletResponse.class), model, authentication);

        assertThat(view).isEqualTo("oauth2/consent");
        assertThat(model.getAttribute("accessDenied")).isEqualTo(true);
        assertThat(model.getAttribute("joinCanApply")).isEqualTo(true);
        assertThat(model.getAttribute("joinPending")).isEqualTo(false);
    }

    @Test
    void joinRequestFailureRedirectsWithSafeErrorCode() {
        RegisteredClientRepository clientRepository = mock(RegisteredClientRepository.class);
        ConsentPageService pageService = mock(ConsentPageService.class);
        ConsentController controller =
                new ConsentController(clientRepository, pageService, mock(CsrfTokenRepository.class));
        doThrow(new ApiException(HttpStatus.CONFLICT, "join_request_pending", "pending"))
                .when(pageService).submitJoinRequest("public-client", "user-1", null);
        Authentication authentication = mock(Authentication.class);
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getName()).thenReturn("user-1");

        String redirect = controller.submitJoinRequest("public-client", "state-1",
                "openid", null, authentication);

        assertThat(redirect).contains("auth_error=identity_not_in_scope")
                .contains("join_error=join_request_pending");
    }

    private RegisteredClient client(String redirectUri) {
        return RegisteredClient.withId("registered-id")
                .clientId("public-client")
                .clientName("PUBLIC client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(redirectUri)
                .scope("openid")
                .build();
    }
}

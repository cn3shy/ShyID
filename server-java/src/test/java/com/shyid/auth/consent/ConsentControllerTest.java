package com.shyid.auth.consent;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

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

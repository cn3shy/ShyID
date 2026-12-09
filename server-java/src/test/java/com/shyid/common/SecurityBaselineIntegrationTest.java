package com.shyid.common;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class SecurityBaselineIntegrationTest {

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Test
    void healthResponseHasSecurityHeaders() throws Exception {
        HttpResponse<String> response = get("/healthz");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Security-Policy").orElse(""))
                .contains("default-src 'self'")
                .contains("frame-ancestors 'none'");
        assertThat(response.headers().firstValue("X-Frame-Options")).contains("DENY");
        assertThat(response.headers().firstValue("Referrer-Policy"))
                .contains("strict-origin-when-cross-origin");
        assertThat(response.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(response.headers().firstValue("Strict-Transport-Security")).isEmpty();
    }

    @Test
    void csrfEndpointReturnsTokenAndHostOnlySessionCookie() throws Exception {
        HttpResponse<String> response = get("/api/v1/csrf");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"headerName\":\"X-CSRF-TOKEN\"")
                .contains("\"parameterName\":\"_csrf\"")
                .contains("\"token\"");

        String setCookie = response.headers().firstValue("set-cookie").orElse("");
        assertThat(setCookie).contains("SHYID_SESSION=")
                .contains("Path=/")
                .contains("HttpOnly")
                .contains("SameSite=Lax");
        assertThat(setCookie).doesNotContain("Max-Age").doesNotContain("Domain=")
                .doesNotContain("Secure");
    }

    @Test
    void protectedApiReturnsJsonUnauthorized() throws Exception {
        HttpResponse<String> response = get("/api/v1/me");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"error\":\"unauthorized\"")
                .contains("\"requestId\"");
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}

package com.shyid.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.model.AppClient;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class UnifiedLogoutService {

    private static final String BACKCHANNEL_EVENT =
            "http://schemas.openid.net/event/backchannel-logout";

    private final SessionService sessionService;
    private final UserAuthorizationCleanup authorizationCleanup;
    private final AppClientMapper appClientMapper;
    private final JwtEncoder jwtEncoder;
    private final ShyIdProperties properties;
    private final AuditService auditService;
    private final HttpClient httpClient;

    public UnifiedLogoutService(SessionService sessionService,
                                UserAuthorizationCleanup authorizationCleanup,
                                AppClientMapper appClientMapper,
                                JwtEncoder jwtEncoder,
                                ShyIdProperties properties,
                                AuditService auditService) {
        this.sessionService = sessionService;
        this.authorizationCleanup = authorizationCleanup;
        this.appClientMapper = appClientMapper;
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
        this.auditService = auditService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public void logoutAll(String userId, String reason) {
        sessionService.revokeAll(userId);
        authorizationCleanup.revokeAll(userId);
        notifyAllClients(userId, reason);
        auditService.record(userId, "user.logout_all", "USER", userId,
                Map.of("reason", reason), null);
    }

    public void notifyAllClients(String userId, String reason) {
        List<AppClient> clients = appClientMapper.selectList(new QueryWrapper<AppClient>()
                .isNotNull("backchannel_logout_uri")
                .eq("enabled", true)
                .isNull("archived_at"));
        for (AppClient client : clients) {
            notifyClient(userId, client, reason);
        }
    }

    public void notifyClient(String userId, AppClient client, String reason) {
        if (userId == null || client == null || client.backchannelLogoutUri == null
                || client.backchannelLogoutUri.isBlank()) {
            return;
        }
        String token;
        try {
            Instant now = Instant.now();
            JwtClaimsSet claims = JwtClaimsSet.builder()
                    .issuer(properties.issuer())
                    .audience(List.of(client.clientId))
                    .issuedAt(now)
                    .expiresAt(now.plusSeconds(60))
                    .id(UUID.randomUUID().toString())
                    .subject(userId)
                    .claim("events", Map.of(BACKCHANNEL_EVENT, Map.of()))
                    .build();
            JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                    .type("logout+jwt")
                    .build();
            token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims))
                    .getTokenValue();
        } catch (RuntimeException exception) {
            auditService.record(userId, "oidc.backchannel_logout_failed", "APP_CLIENT",
                    client.clientId, Map.of("reason", "token_signing_failed"), null);
            return;
        }
        String body = "logout_token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(client.backchannelLogoutUri))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .whenComplete((response, error) -> {
                    boolean delivered = error == null && response.statusCode() >= 200
                            && response.statusCode() < 300;
                    auditService.record(userId,
                            delivered ? "oidc.backchannel_logout_delivered"
                                    : "oidc.backchannel_logout_failed",
                            "APP_CLIENT", client.clientId,
                            Map.of("reason", reason,
                                    "status", response == null ? 0 : response.statusCode()),
                            null);
                });
    }

    public void notifyApp(String userId, String appId, String reason) {
        appClientMapper.selectList(new QueryWrapper<AppClient>()
                        .eq("app_id", appId)
                        .isNotNull("backchannel_logout_uri")
                        .eq("enabled", true)
                        .isNull("archived_at"))
                .forEach(client -> notifyClient(userId, client, reason));
    }
}

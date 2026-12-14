package com.shyid.app.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
public class AdminAppService {

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final PasswordEncoder CLIENT_SECRET_ENCODER =
            PasswordEncoderFactories.createDelegatingPasswordEncoder();

    private final AppMapper appMapper;
    private final AppClientMapper appClientMapper;
    private final RegisteredClientRepository registeredClientRepository;
    private final AuditService auditService;

    public AdminAppService(AppMapper appMapper, AppClientMapper appClientMapper,
                           RegisteredClientRepository registeredClientRepository,
                           AuditService auditService) {
        this.appMapper = appMapper;
        this.appClientMapper = appClientMapper;
        this.registeredClientRepository = registeredClientRepository;
        this.auditService = auditService;
    }

    @Transactional
    public AppResponse createApp(CreateAppRequest request, String actorId) {
        String id = request.id() == null || request.id().isBlank()
                ? "app-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8)
                : request.id().trim().toLowerCase(Locale.ROOT);
        if (appMapper.selectById(id) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "app_exists", "这个应用 ID 已被使用");
        }
        Instant now = Instant.now();
        App app = new App();
        app.id = id;
        app.dockNo = nextDockNo();
        app.name = request.name().trim();
        app.description = trimToNull(request.description());
        app.logoUrl = trimToNull(request.logoUrl());
        app.homepageUrl = trimToNull(request.homepageUrl());
        app.type = request.type() == null ? "THIRD_PARTY" : request.type();
        app.status = "ACTIVE";
        app.settings = "{}";
        app.createdAt = now;
        app.updatedAt = now;
        appMapper.insert(app);
        auditService.record(actorId, "app.created", "APP", app.id, null, null);
        return toResponse(app);
    }

    public List<AppResponse> listApps() {
        return appMapper.selectList(new QueryWrapper<App>().orderByDesc("created_at"))
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public AppResponse updateApp(String appId, UpdateAppRequest request, String actorId) {
        App app = requireApp(appId);
        if (request.name() != null) {
            app.name = request.name().trim();
        }
        if (request.description() != null) {
            app.description = trimToNull(request.description());
        }
        if (request.logoUrl() != null) {
            app.logoUrl = trimToNull(request.logoUrl());
        }
        if (request.homepageUrl() != null) {
            app.homepageUrl = trimToNull(request.homepageUrl());
        }
        if (request.status() != null) {
            app.status = request.status();
        }
        app.updatedAt = Instant.now();
        appMapper.updateById(app);
        auditService.record(actorId, "app.updated", "APP", app.id, null, null);
        return toResponse(app);
    }

    @Transactional
    public ClientResponse createClient(String appId, CreateClientRequest request, String actorId) {
        App app = requireApp(appId);
        String kind = request.kind() == null ? "WEB" : request.kind();
        List<String> redirectUris = request.redirectUris() == null ? List.of()
                : request.redirectUris().stream().filter(Objects::nonNull)
                .map(String::trim).filter(value -> !value.isEmpty()).toList();
        if (("WEB".equals(kind) || "PUBLIC".equals(kind)) && redirectUris.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "redirect_uri_required",
                    "WEB / PUBLIC 客户端至少需要一个回调地址");
        }

        List<String> scopes = request.scopes() == null ? List.of()
                : request.scopes().stream().filter(Objects::nonNull)
                .map(String::trim).filter(value -> !value.isEmpty()).toList();
        if (scopes.isEmpty()) {
            scopes = "SERVICE".equals(kind)
                    ? List.of("internal.user.read")
                    : List.of(OidcScopes.OPENID, OidcScopes.PROFILE);
        }
        if (!"SERVICE".equals(kind) && !scopes.contains(OidcScopes.OPENID)) {
            scopes = new java.util.ArrayList<>(scopes);
            scopes.add(0, OidcScopes.OPENID);
        }

        String clientId = nextClientId();
        String secret = "PUBLIC".equals(kind) ? null : randomSecret();
        RegisteredClient.Builder builder = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(clientId)
                .clientName(request.clientName().trim())
                .clientSettings(clientSettings(kind))
                .tokenSettings(TokenSettings.builder()
                        .reuseRefreshTokens(false)
                        .authorizationCodeTimeToLive(Duration.ofSeconds(60))
                        .accessTokenTimeToLive(Duration.ofMinutes(15))
                        .refreshTokenTimeToLive(Duration.ofDays(30))
                        .build());
        for (String scope : scopes) {
            builder.scope(scope);
        }
        redirectUris.forEach(builder::redirectUri);

        switch (kind) {
            case "PUBLIC" -> builder
                    .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE);
            case "SERVICE" -> builder
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .clientSecret(CLIENT_SECRET_ENCODER.encode(secret))
                    .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS);
            default -> builder
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .clientSecret(CLIENT_SECRET_ENCODER.encode(secret))
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN);
        }

        RegisteredClient client = builder.build();
        registeredClientRepository.save(client);

        AppClient mapping = new AppClient();
        mapping.appId = app.id;
        mapping.clientId = clientId;
        mapping.kind = kind;
        mapping.enabled = true;
        mapping.createdAt = Instant.now();
        appClientMapper.insert(mapping);

        auditService.record(actorId, "app.client_created", "APP_CLIENT", clientId, null, null);
        return new ClientResponse(clientId, client.getClientName(), kind, true, secret);
    }

    public List<ClientResponse> listClients(String appId) {
        requireApp(appId);
        return appClientMapper.selectList(new QueryWrapper<AppClient>()
                        .eq("app_id", appId).orderByDesc("created_at"))
                .stream()
                .map(mapping -> {
                    RegisteredClient client = registeredClientRepository.findByClientId(mapping.clientId);
                    return new ClientResponse(mapping.clientId,
                            client == null ? mapping.clientId : client.getClientName(),
                            mapping.kind, mapping.enabled, null);
                })
                .toList();
    }

    @Transactional
    public ClientResponse setClientEnabled(String appId, String clientId, boolean enabled, String actorId) {
        requireApp(appId);
        AppClient mapping = appClientMapper.findByClientId(clientId);
        if (mapping == null || !appId.equals(mapping.appId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "client_not_found", "没有找到这个客户端");
        }
        mapping.enabled = enabled;
        appClientMapper.updateById(mapping);
        auditService.record(actorId, enabled ? "app.client_enabled" : "app.client_disabled",
                "APP_CLIENT", clientId, null, null);
        RegisteredClient client = registeredClientRepository.findByClientId(clientId);
        return new ClientResponse(clientId, client == null ? clientId : client.getClientName(),
                mapping.kind, mapping.enabled, null);
    }

    private App requireApp(String appId) {
        App app = appMapper.selectById(appId);
        if (app == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "app_not_found", "没有找到这个 Shy港");
        }
        return app;
    }

    /**
     * FIRST_PARTY apps may be trusted to operate on any user's points/data
     * without per-user consent (design 6.3). Changing it is audited.
     */
    @Transactional
    public AppResponse setUnauthorizedAccess(String appId, boolean allowed, String actorId) {
        App app = requireApp(appId);
        if (!"FIRST_PARTY".equals(app.type)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "first_party_only",
                    "只有自有应用（FIRST_PARTY）可以开放未授权访问。");
        }
        tools.jackson.databind.ObjectMapper mapper = new tools.jackson.databind.json.JsonMapper();
        tools.jackson.databind.JsonNode root;
        try {
            root = mapper.readTree(app.settings == null || app.settings.isBlank()
                    ? "{}" : app.settings);
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.CONFLICT, "settings_invalid",
                    "应用 settings 不是合法 JSON，请先修复。");
        }
        tools.jackson.databind.node.ObjectNode object =
                (tools.jackson.databind.node.ObjectNode) root;
        object.withObject("api").put("allow_unauthorized", allowed);
        app.settings = object.toString();
        app.updatedAt = Instant.now();
        appMapper.updateById(app);
        auditService.record(actorId, "app.allow_unauthorized_changed", "APP", appId,
                java.util.Map.of("allowUnauthorized", allowed), null);
        return toResponse(app);
    }

    private ClientSettings clientSettings(String kind) {
        boolean consentRequired = !"SERVICE".equals(kind);
        return ClientSettings.builder()
                .requireAuthorizationConsent(consentRequired)
                .requireProofKey("PUBLIC".equals(kind))
                .build();
    }

    private String nextClientId() {
        for (int i = 0; i < 5; i++) {
            String candidate = "shyid-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            if (registeredClientRepository.findByClientId(candidate) == null) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not allocate a client id");
    }

    private String nextDockNo() {
        for (int i = 0; i < 5; i++) {
            StringBuilder value = new StringBuilder("SHY-");
            for (int j = 0; j < 8; j++) {
                value.append(BASE32.charAt(RANDOM.nextInt(BASE32.length())));
            }
            String candidate = value.toString();
            Long count = appMapper.selectCount(new QueryWrapper<App>().eq("dock_no", candidate));
            if (count == null || count == 0) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not allocate a dock number");
    }

    private String randomSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private AppResponse toResponse(App app) {
        return new AppResponse(app.id, app.dockNo, app.name, app.description, app.logoUrl,
                app.homepageUrl, app.type, app.status, app.createdAt);
    }
}

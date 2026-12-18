package com.shyid.app.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.AppJoinRequestResponse;
import com.shyid.app.dto.ClientDiagnosticsResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.ClientSecretResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.dto.UpdateAppOwnerRequest;
import com.shyid.app.dto.UpdateClientRequest;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppClientSecretMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.app.model.AppClientSecret;
import com.shyid.auth.oidc.OAuthScopeCatalog;
import com.shyid.common.audit.AuditService;
import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import com.shyid.user.model.UserStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

@Service
public class AdminAppService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final PasswordEncoder CLIENT_SECRET_ENCODER =
            PasswordEncoderFactories.createDelegatingPasswordEncoder();

    private final AppMapper appMapper;
    private final AppClientMapper appClientMapper;
    private final UserConsentMapper userConsentMapper;
    private final UserMapper userMapper;
    private final RegisteredClientRepository registeredClientRepository;
    private final AuditService auditService;
    private final AppJoinRequestService joinRequestService;
    private final AppClientSecretMapper secretMapper;
    private final ShyIdProperties properties;

    @Autowired
    public AdminAppService(AppMapper appMapper, AppClientMapper appClientMapper,
                           UserConsentMapper userConsentMapper,
                           UserMapper userMapper,
                           RegisteredClientRepository registeredClientRepository,
                           AuditService auditService,
                           AppJoinRequestService joinRequestService,
                           AppClientSecretMapper secretMapper,
                           ShyIdProperties properties) {
        this.appMapper = appMapper;
        this.appClientMapper = appClientMapper;
        this.userConsentMapper = userConsentMapper;
        this.userMapper = userMapper;
        this.registeredClientRepository = registeredClientRepository;
        this.auditService = auditService;
        this.joinRequestService = joinRequestService;
        this.secretMapper = secretMapper;
        this.properties = properties;
    }

    public AdminAppService(AppMapper appMapper, AppClientMapper appClientMapper,
                    UserConsentMapper userConsentMapper,
                    UserMapper userMapper,
                    RegisteredClientRepository registeredClientRepository,
                    AuditService auditService,
                    AppJoinRequestService joinRequestService) {
        this(appMapper, appClientMapper, userConsentMapper, userMapper,
                registeredClientRepository, auditService, joinRequestService,
                null, null);
    }

    @Transactional
    public AppResponse createApp(CreateAppRequest request, String actorId, boolean actorIsAdmin) {
        String id = request.id() == null || request.id().isBlank()
                ? "app-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8)
                : request.id().trim().toLowerCase(Locale.ROOT);
        if (appMapper.selectById(id) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "app_exists", "这个应用 ID 已被使用");
        }
        Instant now = Instant.now();
        App app = new App();
        app.id = id;
        app.name = request.name().trim();
        app.description = trimToNull(request.description());
        app.logoUrl = trimToNull(request.logoUrl());
        app.homepageUrl = trimToNull(request.homepageUrl());
        app.ownerUserId = actorId;
        app.status = "ACTIVE";
        app.setOpenLogin(request.openLogin() == null || request.openLogin());
        app.createdAt = now;
        app.updatedAt = now;
        appMapper.insert(app);
        auditService.record(actorId, "app.created", "APP", app.id,
                new AppAuditDetail(app.ownerUserId), null);
        return toResponse(app);
    }

    public List<AppResponse> listApps() {
        List<App> apps = appMapper.selectList(new QueryWrapper<App>().orderByDesc("created_at"));
        Map<String, User> owners = loadOwners(apps);
        return apps.stream().map(app -> toResponse(app, owners)).toList();
    }

    public List<AppResponse> listAppsByOwner(String ownerUserId) {
        List<App> apps = appMapper.selectList(new QueryWrapper<App>()
                        .eq("owner_user_id", ownerUserId)
                        .orderByDesc("created_at"));
        Map<String, User> owners = loadOwners(apps);
        return apps.stream().map(app -> toResponse(app, owners)).toList();
    }

    @Transactional
    public AppResponse updateApp(String appId, UpdateAppRequest request, String actorId,
                                 boolean actorIsAdmin) {
        App app = requireApp(appId);
        if (!actorIsAdmin) {
            requireOwnedApp(app, actorId);
        }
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
        boolean wasOpenLogin = app.isOpenLogin();
        if (request.openLogin() != null) {
            app.setOpenLogin(request.openLogin());
        }
        app.updatedAt = Instant.now();
        appMapper.updateById(app);
        if (!wasOpenLogin && app.isOpenLogin()) {
            joinRequestService.cancelPendingForOpenLogin(app.id, actorId);
        }
        auditService.record(actorId, "app.updated", "APP", app.id,
                new AppAuditDetail(app.ownerUserId), null);
        return toResponse(app);
    }

    @Transactional
    public AppResponse changeOwner(String appId, UpdateAppOwnerRequest request, String actorId) {
        App app = requireApp(appId);
        User newOwner = userMapper.selectById(request.ownerUserId().trim());
        if (newOwner == null || !UserStatus.ACTIVE.name().equals(newOwner.getStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_app_owner",
                    "新归属用户不存在或状态不正常");
        }
        UserRole role;
        try {
            role = UserRole.from(newOwner.getRole());
        } catch (IllegalArgumentException exception) {
            role = null;
        }
        if (!EnumSet.of(UserRole.DEVELOPER, UserRole.ADMIN, UserRole.OWNER).contains(role)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_app_owner",
                    "应用只能归属给状态正常的开发者或管理员");
        }
        String previousOwnerId = app.ownerUserId;
        if (Objects.equals(previousOwnerId, newOwner.getId())) {
            return toResponse(app);
        }
        app.ownerUserId = newOwner.getId();
        app.updatedAt = Instant.now();
        appMapper.updateById(app);
        auditService.record(actorId, "app.owner_changed", "APP", app.id,
                new OwnerAuditDetail(previousOwnerId, app.ownerUserId), null);
        return toResponse(app);
    }

    public List<AppJoinRequestResponse> listJoinRequests(String appId) {
        return joinRequestService.listPending(appId);
    }

    public AppJoinRequestResponse reviewJoinRequest(String appId, long requestId,
                                                    String decision, String actorId) {
        return joinRequestService.review(appId, requestId, decision, actorId);
    }

    @Transactional
    public ClientResponse createClient(String appId, CreateClientRequest request, String actorId) {
        App app = requireApp(appId);
        String kind = request.kind() == null ? "WEB" : request.kind();
        List<String> redirectUris = normalizeUris(request.redirectUris());
        if (redirectUris.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "redirect_uri_required",
                    "WEB / PUBLIC 客户端至少需要一个回调地址");
        }
        validateRedirectUris(kind, redirectUris);
        List<String> postLogoutRedirectUris = normalizeUris(request.postLogoutRedirectUris());
        validateLogoutRedirectUris(postLogoutRedirectUris);
        String backchannelLogoutUri = trimToNull(request.backchannelLogoutUri());
        validateBackchannelUri(backchannelLogoutUri);
        if ("WEB".equals(kind) && Boolean.TRUE.equals(request.deviceFlowEnabled())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "device_flow_public_only",
                    "Device Grant 只能配置给 PUBLIC 客户端。");
        }
        List<String> scopes = OAuthScopeCatalog.normalize(request.scopes());

        String clientId = nextClientId();
        String secret = "PUBLIC".equals(kind) ? null : randomSecret();
        boolean deviceFlowEnabled = "PUBLIC".equals(kind)
                && Boolean.TRUE.equals(request.deviceFlowEnabled());
        TokenSettings tokenSettings = tokenSettings(null,
                request.accessTokenTtlSeconds(), request.refreshTokenTtlSeconds(),
                request.deviceCodeTtlSeconds(), deviceFlowEnabled);
        RegisteredClient.Builder builder = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(clientId)
                .clientName(request.clientName().trim())
                .clientSettings(clientSettings(kind))
                .tokenSettings(tokenSettings);
        scopes.forEach(builder::scope);
        redirectUris.forEach(builder::redirectUri);
        postLogoutRedirectUris.forEach(builder::postLogoutRedirectUri);

        if ("PUBLIC".equals(kind)) {
            builder.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN);
            if (deviceFlowEnabled) {
                builder.authorizationGrantType(AuthorizationGrantType.DEVICE_CODE);
            }
        } else {
            builder.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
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
        mapping.deviceFlowEnabled = deviceFlowEnabled;
        mapping.requireMfa = Boolean.TRUE.equals(request.requireMfa());
        mapping.backchannelLogoutUri = backchannelLogoutUri;
        mapping.audience = trimToNull(request.audience());
        mapping.createdAt = Instant.now();
        appClientMapper.insert(mapping);
        if (secret != null) {
            insertSecret(clientId, client.getClientSecret(), "ACTIVE", Instant.now(), null);
        }

        auditService.record(actorId, "app.client_created", "APP_CLIENT", clientId,
                new ClientAuditDetail(kind, scopes), null);
        return toResponse(mapping, client, secret);
    }

    public List<ClientResponse> listClients(String appId) {
        requireApp(appId);
        return appClientMapper.selectList(new QueryWrapper<AppClient>()
                        .eq("app_id", appId).orderByDesc("created_at"))
                .stream()
                .map(mapping -> toResponse(mapping,
                        registeredClientRepository.findByClientId(mapping.clientId), null))
                .toList();
    }

    @Transactional
    public ClientResponse updateClient(String appId, String clientId,
                                       UpdateClientRequest request, String actorId) {
        App app = requireApp(appId);
        AppClient mapping = appClientMapper.findByClientId(clientId);
        if (mapping == null || !appId.equals(mapping.appId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "client_not_found", "没有找到这个客户端");
        }
        RegisteredClient client = registeredClientRepository.findByClientId(clientId);
        if (client == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "client_not_found", "没有找到这个客户端");
        }
        if (mapping.archivedAt != null) {
            throw new ApiException(HttpStatus.CONFLICT, "client_archived",
                    "已归档的客户端不能继续修改。");
        }
        List<String> scopes = request.scopes() == null
                ? new ArrayList<>(client.getScopes())
                : OAuthScopeCatalog.normalize(request.scopes());
        List<String> redirectUris = request.redirectUris() == null
                ? new ArrayList<>(client.getRedirectUris())
                : normalizeUris(request.redirectUris());
        if (redirectUris.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "redirect_uri_required",
                    "客户端至少需要一个回调地址。");
        }
        validateRedirectUris(mapping.kind, redirectUris);
        List<String> postLogoutRedirectUris = request.postLogoutRedirectUris() == null
                ? new ArrayList<>(client.getPostLogoutRedirectUris())
                : normalizeUris(request.postLogoutRedirectUris());
        validateLogoutRedirectUris(postLogoutRedirectUris);
        String backchannelLogoutUri = request.backchannelLogoutUri() == null
                ? mapping.backchannelLogoutUri
                : trimToNull(request.backchannelLogoutUri());
        validateBackchannelUri(backchannelLogoutUri);
        boolean deviceFlowEnabled = request.deviceFlowEnabled() == null
                ? mapping.deviceFlowEnabled
                : request.deviceFlowEnabled();
        if ("WEB".equals(mapping.kind) && deviceFlowEnabled) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "device_flow_public_only",
                    "Device Grant 只能配置给 PUBLIC 客户端。");
        }
        boolean securityChanged = !scopes.equals(new ArrayList<>(client.getScopes()))
                || !redirectUris.equals(new ArrayList<>(client.getRedirectUris()))
                || deviceFlowEnabled != mapping.deviceFlowEnabled;
        if (request.enabled() != null) {
            mapping.enabled = request.enabled();
        }
        if (request.requireMfa() != null) {
            mapping.requireMfa = request.requireMfa();
        }
        mapping.deviceFlowEnabled = deviceFlowEnabled;
        mapping.backchannelLogoutUri = backchannelLogoutUri;
        if (request.audience() != null) {
            mapping.audience = trimToNull(request.audience());
        }
        appClientMapper.updateById(mapping);

        String clientName = request.clientName() == null
                ? client.getClientName() : request.clientName().trim();
        TokenSettings tokenSettings = tokenSettings(client.getTokenSettings(),
                request.accessTokenTtlSeconds(), request.refreshTokenTtlSeconds(),
                request.deviceCodeTtlSeconds(), deviceFlowEnabled);
        RegisteredClient updated = rebuildClient(client, clientName, scopes, redirectUris,
                postLogoutRedirectUris, deviceFlowEnabled, tokenSettings);
        registeredClientRepository.save(updated);
        client = updated;
        if (securityChanged) {
            revokeClientAuthorizations(clientId);
        }
        auditService.record(actorId, "app.client_updated", "APP_CLIENT", clientId,
                new ClientAuditDetail(mapping.kind, new ArrayList<>(client.getScopes())), null);
        return toResponse(mapping, client, null);
    }

    @Transactional
    public ClientSecretResponse rotateClientSecret(String appId, String clientId,
                                                   String actorId) {
        requireApp(appId);
        AppClient mapping = requireClient(appId, clientId);
        if (mapping.archivedAt != null) {
            throw new ApiException(HttpStatus.CONFLICT, "client_archived",
                    "已归档的客户端不能轮换 Secret。");
        }
        if (!"WEB".equals(mapping.kind)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "public_client_has_no_secret",
                    "PUBLIC 客户端没有 client secret。");
        }
        RegisteredClient client = registeredClientRepository.findByClientId(clientId);
        if (client == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "client_not_found", "没有找到这个客户端");
        }
        Instant now = Instant.now();
        Instant graceExpiresAt = now.plus(Duration.ofHours(
                properties == null ? 24 : properties.clientSecretGraceHours()));
        if (secretMapper != null) {
            secretMapper.markActiveGrace(clientId, graceExpiresAt);
        }
        String newSecret = randomSecret();
        RegisteredClient updated = rebuildClient(client, client.getClientName(),
                new ArrayList<>(client.getScopes()), new ArrayList<>(client.getRedirectUris()),
                new ArrayList<>(client.getPostLogoutRedirectUris()), mapping.deviceFlowEnabled,
                client.getTokenSettings(), CLIENT_SECRET_ENCODER.encode(newSecret));
        registeredClientRepository.save(updated);
        insertSecret(clientId, updated.getClientSecret(), "ACTIVE", now, null);
        auditService.record(actorId, "app.client_secret_rotated", "APP_CLIENT", clientId,
                Map.of("graceExpiresAt", graceExpiresAt.toString()), null);
        return new ClientSecretResponse(clientId, newSecret, graceExpiresAt);
    }

    @Transactional
    public void archiveClient(String appId, String clientId, String actorId) {
        requireApp(appId);
        AppClient mapping = requireClient(appId, clientId);
        if (mapping.archivedAt == null) {
            mapping.archivedAt = Instant.now();
            mapping.enabled = false;
            appClientMapper.updateById(mapping);
            if (secretMapper != null) {
                secretMapper.retireAll(clientId, Instant.now());
            }
            revokeClientAuthorizations(clientId);
            auditService.record(actorId, "app.client_archived", "APP_CLIENT",
                    clientId, null, null);
        }
    }

    public ClientDiagnosticsResponse diagnoseClient(String appId, String clientId) {
        requireApp(appId);
        AppClient mapping = requireClient(appId, clientId);
        RegisteredClient client = registeredClientRepository.findByClientId(clientId);
        List<String> checks = new ArrayList<>();
        if (client == null) {
            checks.add("OAuth 客户端记录不存在");
        } else {
            checks.add(client.getRedirectUris().isEmpty()
                    ? "缺少回调地址" : "回调地址已配置");
            checks.add(client.getPostLogoutRedirectUris().isEmpty()
                    ? "未配置登出后回跳地址" : "登出后回跳地址已配置");
            checks.add(mapping.backchannelLogoutUri == null
                    ? "未配置 Back-Channel Logout" : "Back-Channel Logout 已配置");
            checks.add(mapping.deviceFlowEnabled
                    ? "Device Grant 已启用" : "Device Grant 未启用");
        }
        checks.add(mapping.enabled ? "客户端已启用" : "客户端已停用");
        checks.add(mapping.archivedAt == null ? "客户端未归档" : "客户端已归档");
        boolean healthy = client != null && mapping.enabled && mapping.archivedAt == null;
        return new ClientDiagnosticsResponse(healthy, checks);
    }

    @Scheduled(cron = "0 10 * * * *")
    public void retireExpiredClientSecrets() {
        if (secretMapper != null) {
            secretMapper.retireExpired(Instant.now());
        }
    }

    public App requireOwnedApp(String appId, String ownerUserId) {
        return requireOwnedApp(requireApp(appId), ownerUserId);
    }

    private App requireOwnedApp(App app, String ownerUserId) {
        if (!Objects.equals(app.ownerUserId, ownerUserId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "app_not_owned",
                    "只能管理自己名下的应用。");
        }
        return app;
    }

    private void revokeClientAuthorizations(String clientId) {
        userConsentMapper.revokeRefreshTokensByClientId(clientId, Timestamp.from(Instant.now()));
        userConsentMapper.deleteAuthorizationsByClientId(clientId);
        userConsentMapper.deleteConsentsByClientId(clientId);
    }

    private void validateRedirectUris(String kind, List<String> redirectUris) {
        for (String redirectUri : redirectUris) {
            validateAbsoluteUri(redirectUri, invalidRedirectUri());
        }
    }

    private ApiException invalidRedirectUri() {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_redirect_uri",
                "回调地址只允许 HTTPS 或本机回环 HTTP 地址");
    }

    private void validateLogoutRedirectUris(List<String> uris) {
        ApiException invalid = new ApiException(HttpStatus.BAD_REQUEST,
                "invalid_logout_redirect_uri",
                "登出回跳地址只允许 HTTPS 或本机回环 HTTP 地址");
        uris.forEach(uri -> validateAbsoluteUri(uri, invalid));
    }

    private void validateBackchannelUri(String value) {
        if (value == null) {
            return;
        }
        validateAbsoluteUri(value, new ApiException(HttpStatus.BAD_REQUEST,
                "invalid_backchannel_logout_uri",
                "Back-Channel Logout 地址只允许 HTTPS 或本机回环 HTTP 地址"));
    }

    private void validateAbsoluteUri(String value, ApiException invalid) {
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException | IllegalArgumentException exception) {
            throw invalid;
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        int port = uri.getPort();
        if (uri.getRawFragment() != null || uri.getRawUserInfo() != null || host == null
                || port == 0 || port > 65535) {
            throw invalid;
        }
        if ("https".equalsIgnoreCase(scheme)) {
            return;
        }
        if ("http".equalsIgnoreCase(scheme) && isLoopbackHost(host)) {
            return;
        }
        throw invalid;
    }

    private List<String> normalizeUris(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream().filter(Objects::nonNull).map(String::trim)
                .filter(value -> !value.isEmpty()).distinct().toList();
    }

    private boolean isLoopbackHost(String host) {
        if ("localhost".equalsIgnoreCase(host)
                || "::1".equals(host)
                || "[::1]".equals(host)
                || "0:0:0:0:0:0:0:1".equals(host)
                || "[0:0:0:0:0:0:0:1]".equals(host)) {
            return true;
        }
        String[] octets = host.split("\\.");
        if (octets.length != 4) {
            return false;
        }
        try {
            for (int index = 0; index < octets.length; index++) {
                int value = Integer.parseInt(octets[index]);
                if (value < 0 || value > 255 || (index == 0 && value != 127)
                        || (index == 3 && value == 0)) {
                    return false;
                }
            }
            return true;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private RegisteredClient rebuildClient(RegisteredClient client, String clientName,
                                           List<String> scopes, List<String> redirectUris,
                                           List<String> postLogoutRedirectUris,
                                           boolean deviceFlowEnabled,
                                           TokenSettings tokenSettings) {
        return rebuildClient(client, clientName, scopes, redirectUris, postLogoutRedirectUris,
                deviceFlowEnabled, tokenSettings, client.getClientSecret());
    }

    private RegisteredClient rebuildClient(RegisteredClient client, String clientName,
                                           List<String> scopes, List<String> redirectUris,
                                           List<String> postLogoutRedirectUris,
                                           boolean deviceFlowEnabled,
                                           TokenSettings tokenSettings,
                                           String clientSecret) {
        RegisteredClient.Builder builder = RegisteredClient.withId(client.getId())
                .clientId(client.getClientId())
                .clientName(clientName)
                .clientSettings(client.getClientSettings())
                .tokenSettings(tokenSettings);
        if (clientSecret != null) {
            builder.clientSecret(clientSecret);
        }
        client.getClientAuthenticationMethods().forEach(builder::clientAuthenticationMethod);
        builder.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE);
        builder.authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN);
        if (deviceFlowEnabled
                && client.getClientAuthenticationMethods().contains(ClientAuthenticationMethod.NONE)) {
            builder.authorizationGrantType(AuthorizationGrantType.DEVICE_CODE);
        }
        redirectUris.forEach(builder::redirectUri);
        postLogoutRedirectUris.forEach(builder::postLogoutRedirectUri);
        scopes.forEach(builder::scope);
        return builder.build();
    }

    private TokenSettings tokenSettings(TokenSettings existing, Long accessSeconds,
                                        Long refreshSeconds, Long deviceSeconds,
                                        boolean deviceFlowEnabled) {
        long access = boundedTtl(accessSeconds, existing == null ? Duration.ofMinutes(15)
                : existing.getAccessTokenTimeToLive(), 60, Duration.ofDays(1).toSeconds());
        long refresh = boundedTtl(refreshSeconds, existing == null ? Duration.ofDays(30)
                : existing.getRefreshTokenTimeToLive(), Duration.ofHours(1).toSeconds(),
                Duration.ofDays(365).toSeconds());
        long device = boundedTtl(deviceSeconds, existing == null ? Duration.ofMinutes(10)
                : existing.getDeviceCodeTimeToLive(), 60, Duration.ofHours(1).toSeconds());
        return TokenSettings.builder()
                .reuseRefreshTokens(false)
                .authorizationCodeTimeToLive(existing == null
                        ? Duration.ofSeconds(60) : existing.getAuthorizationCodeTimeToLive())
                .accessTokenTimeToLive(Duration.ofSeconds(access))
                .refreshTokenTimeToLive(Duration.ofSeconds(refresh))
                .deviceCodeTimeToLive(Duration.ofSeconds(deviceFlowEnabled ? device : 600))
                .build();
    }

    private long boundedTtl(Long requested, Duration fallback, long minimum, long maximum) {
        long value = requested == null ? fallback.toSeconds() : requested;
        if (value < minimum || value > maximum) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_token_ttl",
                    "Token 有效期必须在允许范围内。");
        }
        return value;
    }

    private void insertSecret(String clientId, String secretHash, String status,
                              Instant createdAt, Instant expiresAt) {
        if (secretMapper == null) {
            return;
        }
        AppClientSecret secret = new AppClientSecret();
        secret.clientId = clientId;
        secret.secretHash = secretHash;
        secret.status = status;
        secret.createdAt = createdAt;
        secret.expiresAt = expiresAt;
        secretMapper.insert(secret);
    }

    private ClientSettings clientSettings(String kind) {
        return ClientSettings.builder()
                .requireAuthorizationConsent(true)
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

    private App requireApp(String appId) {
        App app = appMapper.selectById(appId);
        if (app == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "app_not_found", "没有找到这个应用");
        }
        return app;
    }

    private AppClient requireClient(String appId, String clientId) {
        AppClient mapping = appClientMapper.findByClientId(clientId);
        if (mapping == null || !appId.equals(mapping.appId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "client_not_found", "没有找到这个客户端");
        }
        return mapping;
    }

    private AppResponse toResponse(App app) {
        return toResponse(app, loadOwners(List.of(app)));
    }

    private Map<String, User> loadOwners(List<App> apps) {
        List<String> ownerIds = apps.stream()
                .map(app -> app.ownerUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ownerIds.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(ownerIds).stream()
                .collect(java.util.stream.Collectors.toMap(User::getId, Function.identity()));
    }

    private AppResponse toResponse(App app, Map<String, User> ownersById) {
        User owner = app.ownerUserId == null ? null : ownersById.get(app.ownerUserId);
        return new AppResponse(app.id, app.name, app.description, app.logoUrl, app.homepageUrl,
                app.ownerUserId,
                owner == null ? null : owner.getUsername(),
                owner == null ? null : owner.getDisplayName(),
                app.status, app.isOpenLogin(), app.createdAt);
    }

    private ClientResponse toResponse(AppClient mapping, RegisteredClient client,
                                      String clientSecret) {
        return new ClientResponse(
                mapping.clientId,
                client == null ? mapping.clientId : client.getClientName(),
                mapping.kind,
                mapping.enabled,
                client == null ? List.of() : new ArrayList<>(client.getScopes()),
                client == null ? List.of() : new ArrayList<>(client.getRedirectUris()),
                clientSecret,
                mapping.deviceFlowEnabled,
                mapping.requireMfa,
                client == null ? List.of()
                        : new ArrayList<>(client.getPostLogoutRedirectUris()),
                mapping.backchannelLogoutUri,
                mapping.audience,
                client == null || client.getTokenSettings() == null ? 900
                        : client.getTokenSettings().getAccessTokenTimeToLive().toSeconds(),
                client == null || client.getTokenSettings() == null ? 2_592_000
                        : client.getTokenSettings().getRefreshTokenTimeToLive().toSeconds(),
                client == null || client.getTokenSettings() == null ? 600
                        : client.getTokenSettings().getDeviceCodeTimeToLive().toSeconds(),
                mapping.archivedAt != null,
                secretMapper != null && secretMapper.countActiveGrace(
                        mapping.clientId, Instant.now()) > 0,
                currentGraceExpiry(mapping.clientId)
        );
    }

    private Instant currentGraceExpiry(String clientId) {
        if (secretMapper == null) {
            return null;
        }
        return secretMapper.findUsable(clientId, Instant.now()).stream()
                .filter(secret -> "GRACE".equals(secret.status))
                .map(secret -> secret.expiresAt)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private record AppAuditDetail(String ownerUserId) {
    }

    private record OwnerAuditDetail(String previousOwnerUserId, String ownerUserId) {
    }

    private record ClientAuditDetail(String kind, List<String> scopes) {
    }
}


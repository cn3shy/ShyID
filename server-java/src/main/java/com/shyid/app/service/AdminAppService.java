package com.shyid.app.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.AppJoinRequestResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.dto.UpdateAppOwnerRequest;
import com.shyid.app.dto.UpdateClientRequest;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.auth.oidc.OAuthScopeCatalog;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import com.shyid.user.model.UserStatus;
import org.springframework.http.HttpStatus;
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

    public AdminAppService(AppMapper appMapper, AppClientMapper appClientMapper,
                           UserConsentMapper userConsentMapper,
                           UserMapper userMapper,
                           RegisteredClientRepository registeredClientRepository,
                           AuditService auditService,
                           AppJoinRequestService joinRequestService) {
        this.appMapper = appMapper;
        this.appClientMapper = appClientMapper;
        this.userConsentMapper = userConsentMapper;
        this.userMapper = userMapper;
        this.registeredClientRepository = registeredClientRepository;
        this.auditService = auditService;
        this.joinRequestService = joinRequestService;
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
        List<String> redirectUris = request.redirectUris() == null ? List.of()
                : request.redirectUris().stream().filter(Objects::nonNull)
                .map(String::trim).filter(value -> !value.isEmpty()).toList();
        if (redirectUris.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "redirect_uri_required",
                    "WEB / PUBLIC 客户端至少需要一个回调地址");
        }
        validateRedirectUris(kind, redirectUris);
        List<String> scopes = OAuthScopeCatalog.normalize(request.scopes());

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
        scopes.forEach(builder::scope);
        redirectUris.forEach(builder::redirectUri);

        if ("PUBLIC".equals(kind)) {
            builder.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN);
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
        mapping.createdAt = Instant.now();
        appClientMapper.insert(mapping);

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
        if (request.enabled() != null) {
            mapping.enabled = request.enabled();
            appClientMapper.updateById(mapping);
        }
        if (request.scopes() != null) {
            List<String> scopes = OAuthScopeCatalog.normalize(request.scopes());
            if (!scopes.equals(new ArrayList<>(client.getScopes()))) {
                RegisteredClient updated = copyClientWithScopes(client, scopes);
                registeredClientRepository.save(updated);
                revokeClientAuthorizations(clientId);
                client = updated;
            }
        }
        auditService.record(actorId, "app.client_updated", "APP_CLIENT", clientId,
                new ClientAuditDetail(mapping.kind, new ArrayList<>(client.getScopes())), null);
        return toResponse(mapping, client, null);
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
        if (!"PUBLIC".equals(kind)) {
            return;
        }
        for (String redirectUri : redirectUris) {
            URI uri;
            try {
                uri = new URI(redirectUri);
            } catch (URISyntaxException exception) {
                throw invalidRedirectUri();
            }
            String scheme = uri.getScheme();
            String host = uri.getHost();
            int port = uri.getPort();
            if (uri.getRawFragment() != null || uri.getRawUserInfo() != null || host == null
                    || port == 0 || port > 65535) {
                throw invalidRedirectUri();
            }
            if ("https".equalsIgnoreCase(scheme)) {
                continue;
            }
            if ("http".equalsIgnoreCase(scheme) && isLoopbackHost(host)) {
                continue;
            }
            throw invalidRedirectUri();
        }
    }

    private ApiException invalidRedirectUri() {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_redirect_uri",
                "PUBLIC 客户端只允许 HTTPS 或本机回环 HTTP 回调地址");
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

    private RegisteredClient copyClientWithScopes(RegisteredClient client, List<String> scopes) {
        RegisteredClient.Builder builder = RegisteredClient.withId(client.getId())
                .clientId(client.getClientId())
                .clientName(client.getClientName())
                .clientSettings(client.getClientSettings())
                .tokenSettings(client.getTokenSettings());
        if (client.getClientSecret() != null) {
            builder.clientSecret(client.getClientSecret());
        }
        client.getClientAuthenticationMethods().forEach(builder::clientAuthenticationMethod);
        client.getAuthorizationGrantTypes().forEach(builder::authorizationGrantType);
        client.getRedirectUris().forEach(builder::redirectUri);
        client.getPostLogoutRedirectUris().forEach(builder::postLogoutRedirectUri);
        scopes.forEach(builder::scope);
        return builder.build();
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
                clientSecret
        );
    }

    private record AppAuditDetail(String ownerUserId) {
    }

    private record OwnerAuditDetail(String previousOwnerUserId, String ownerUserId) {
    }

    private record ClientAuditDetail(String kind, List<String> scopes) {
    }
}


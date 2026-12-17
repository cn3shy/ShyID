package com.shyid.auth.consent;

import com.shyid.app.service.AppJoinRequestService;
import com.shyid.common.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.shyid.common.config.SecurityConfig;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
public class ConsentController {

    private static final String CONSENT_SCRIPT_HASH =
            "'sha256-zByWMa03mldexODQHWoRbPuv7w7Y6Yj9w6201-vu41g'";
    private static final DateTimeFormatter JOIN_REQUEST_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private static final Map<String, String> SCOPE_LABELS = Map.ofEntries(
            Map.entry("openid", "使用 ShyID 登录"),
            Map.entry("profile:nickname", "昵称 / 显示名"),
            Map.entry("profile:avatar", "头像"),
            Map.entry("email", "邮箱（仅已验证）")
    );

    private final RegisteredClientRepository registeredClientRepository;
    private final ConsentPageService consentPageService;
    private final CsrfTokenRepository csrfTokenRepository;

    public ConsentController(RegisteredClientRepository registeredClientRepository,
                             ConsentPageService consentPageService,
                             CsrfTokenRepository csrfTokenRepository) {
        this.registeredClientRepository = registeredClientRepository;
        this.consentPageService = consentPageService;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    @GetMapping("/oauth2/consent")
    public String consent(@RequestParam("client_id") String clientId,
                          @RequestParam(value = "state", required = false) String state,
                          @RequestParam(value = "scope", required = false) String scope,
                          @RequestParam(value = "auth_error", required = false) String authError,
                          @RequestParam(value = "join_error", required = false) String joinError,
                          HttpServletRequest request,
                          HttpServletResponse response,
                          Model model,
                          Authentication authentication) {
        RegisteredClient client = registeredClientRepository.findByClientId(clientId);
        if (client == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown client");
        }

        applyConsentCsp(response, client);

        Set<String> requested = resolveScopes(client, scope);
        List<ScopeView> scopeViews = requested.stream()
                .map(code -> new ScopeView(code, SCOPE_LABELS.getOrDefault(code, code),
                        "openid".equals(code)))
                .toList();

        ConsentPageService.AppInfo app = consentPageService.findApp(clientId);
        AppJoinRequestService.JoinState joinState = null;
        boolean accessDenied = false;
        if ("identity_not_in_scope".equals(authError)
                && app != null
                && authentication != null
                && authentication.isAuthenticated()) {
            joinState = consentPageService.joinState(clientId, authentication.getName());
            accessDenied = joinState.kind() != AppJoinRequestService.JoinAccessKind.ALREADY_MEMBER
                    && joinState.kind() != AppJoinRequestService.JoinAccessKind.OPEN_LOGIN;
        }

        CsrfToken csrfToken = csrfToken(request, response);
        model.addAttribute("appName", app == null ? client.getClientName() : app.name());
        model.addAttribute("appLogoUrl", app == null ? null : app.logoUrl());
        model.addAttribute("appDescription", app == null ? null : app.description());
        model.addAttribute("scopes", scopeViews);
        model.addAttribute("hasProfile", requested.contains("profile:nickname")
                || requested.contains("profile:avatar"));
        model.addAttribute("hasOther", requested.contains("email"));
        model.addAttribute("clientId", clientId);
        model.addAttribute("state", state == null ? "" : state);
        model.addAttribute("scopes", scopeViews);
        model.addAttribute("scopeValue", String.join(" ", requested));
        model.addAttribute("devChoice", !accessDenied && app != null
                && authentication != null && authentication.isAuthenticated()
                && consentPageService.canChooseRole(clientId, authentication.getName()));
        model.addAttribute("csrfToken", csrfToken.getToken());
        model.addAttribute("csrfParameterName", csrfToken.getParameterName());
        model.addAttribute("accessDenied", accessDenied);
        model.addAttribute("joinCanApply", joinState != null
                && joinState.kind() == AppJoinRequestService.JoinAccessKind.AVAILABLE);
        model.addAttribute("joinPending", joinState != null
                && joinState.kind() == AppJoinRequestService.JoinAccessKind.PENDING);
        model.addAttribute("joinCooldown", joinState != null
                && joinState.kind() == AppJoinRequestService.JoinAccessKind.COOLDOWN);
        model.addAttribute("joinDisabled", joinState != null
                && joinState.kind() == AppJoinRequestService.JoinAccessKind.DISABLED_MEMBER);
        model.addAttribute("joinRetryAt", joinState != null && joinState.retryAt() != null
                ? JOIN_REQUEST_TIME.format(joinState.retryAt()) : null);
        model.addAttribute("joinError", joinErrorMessage(joinError));
        return "oauth2/consent";
    }

    @PostMapping("/oauth2/consent/join-request")
    public String submitJoinRequest(
            @RequestParam("client_id") String clientId,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "note", required = false) String note,
            Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        try {
            consentPageService.submitJoinRequest(clientId, authentication.getName(), note);
        } catch (ApiException exception) {
            return consentRedirect(clientId, state, scope,
                    "join_error", safeJoinError(exception.getCode()));
        }
        return consentRedirect(clientId, state, scope, null, null);
    }

    private void applyConsentCsp(HttpServletResponse response, RegisteredClient client) {
        response.setHeader("Content-Security-Policy", consentContentSecurityPolicy(client));
    }

    static String consentContentSecurityPolicy(RegisteredClient client) {
        Set<String> formActionSources = new LinkedHashSet<>();
        formActionSources.add("'self'");
        for (String redirectUri : client.getRedirectUris()) {
            String origin = originOf(redirectUri);
            if (origin != null) {
                formActionSources.add(origin);
            }
            String loopbackSource = loopbackAnyPortSource(redirectUri);
            if (loopbackSource != null) {
                formActionSources.add(loopbackSource);
            }
        }
        return SecurityConfig.contentSecurityPolicy(
                String.join(" ", formActionSources), CONSENT_SCRIPT_HASH);
    }

    static String consentScriptSource() {
        return CONSENT_SCRIPT_HASH;
    }

    private static String originOf(String redirectUri) {
        try {
            URI uri = URI.create(redirectUri);
            String scheme = uri.getScheme();
            String host = cspHost(uri.getHost());
            if (scheme == null || host == null) {
                return null;
            }
            String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
            if (!normalizedScheme.equals("https") && !normalizedScheme.equals("http")) {
                return null;
            }
            int port = uri.getPort();
            boolean defaultPort = (normalizedScheme.equals("https") && port == 443)
                    || (normalizedScheme.equals("http") && port == 80);
            String origin = normalizedScheme + "://" + host;
            if (port != -1 && !defaultPort) {
                origin = origin + ":" + port;
            }
            return origin;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String loopbackAnyPortSource(String redirectUri) {
        try {
            URI uri = URI.create(redirectUri);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null || !isLoopbackHost(host)) {
                return null;
            }
            String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
            if (!normalizedScheme.equals("https") && !normalizedScheme.equals("http")) {
                return null;
            }
            return normalizedScheme + "://" + cspHost(host) + ":*";
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String cspHost(String host) {
        if (host == null) {
            return null;
        }
        return host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
    }

    private static boolean isLoopbackHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.equals("localhost")
                || normalized.equals("::1")
                || normalized.equals("[::1]")
                || normalized.equals("0:0:0:0:0:0:0:1")
                || normalized.equals("[0:0:0:0:0:0:0:1]")) {
            return true;
        }
        String[] octets = normalized.split("\\.");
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

    private String consentRedirect(String clientId, String state, String scope,
                                   String resultKey, String resultValue) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/oauth2/consent")
                .queryParam("client_id", clientId)
                .queryParam("state", state == null ? "" : state)
                .queryParam("scope", scope == null ? "" : scope)
                .queryParam("auth_error", "identity_not_in_scope");
        if (resultKey != null) {
            builder.queryParam(resultKey, resultValue);
        }
        return "redirect:" + builder.encode().build().toUriString();
    }

    private static String safeJoinError(String code) {
        return Set.of(
                "join_not_required",
                "membership_disabled",
                "already_member",
                "join_request_pending",
                "join_request_cooldown",
                "join_request_rate_limited",
                "join_note_too_long"
        ).contains(code) ? code : "join_request_failed";
    }

    private static String joinErrorMessage(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return switch (safeJoinError(code)) {
            case "join_not_required" -> "该应用已允许所有 ShyID 用户登录，无需申请。";
            case "membership_disabled" -> "该账号已被此应用禁用，请联系应用管理者重新启用。";
            case "already_member" -> "你已经可以登录这个应用。";
            case "join_request_pending" -> "申请正在等待审批，请勿重复提交。";
            case "join_request_cooldown" -> "申请未通过，请等待冷却时间结束后再试。";
            case "join_request_rate_limited" -> "提交次数过多，请稍后再试。";
            case "join_note_too_long" -> "申请说明不能超过 280 字。";
            default -> "申请提交失败，请稍后再试。";
        };
    }

    private Set<String> resolveScopes(RegisteredClient client, String scope) {
        Set<String> clientScopes = client.getScopes();
        if (scope == null || scope.isBlank()) {
            return clientScopes;
        }
        return Arrays.stream(scope.trim().split("\\s+"))
                .filter(clientScopes::contains)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private CsrfToken csrfToken(HttpServletRequest request, HttpServletResponse response) {
        Object value = request.getAttribute(CsrfToken.class.getName());
        if (value instanceof CsrfToken token) {
            return token;
        }
        CsrfToken token = csrfTokenRepository.loadToken(request);
        if (token == null) {
            token = csrfTokenRepository.generateToken(request);
            csrfTokenRepository.saveToken(token, request, response);
        }
        return token;
    }

    public record ScopeView(String code, String label, boolean required) {
    }
}








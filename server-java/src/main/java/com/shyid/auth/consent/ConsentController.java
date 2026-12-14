package com.shyid.auth.consent;

import com.shyid.common.config.SecurityConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
public class ConsentController {

    private static final Map<String, String> SCOPE_LABELS = Map.ofEntries(
            Map.entry("openid", "使用 ShyID 登录"),
            Map.entry("profile", "你的 ShyID 名片（名字、头像）"),
            Map.entry("email", "你的邮箱（仅已验证）"),
            Map.entry("points", "你的光点余额"),
            Map.entry("vip", "你的 Shine 会员等级"),
            Map.entry("app_roles", "你在该 Shy港中的角色"),
            Map.entry("entitlements", "你的应用权益")
    );

    private final RegisteredClientRepository registeredClientRepository;
    private final CsrfTokenRepository csrfTokenRepository;

    public ConsentController(RegisteredClientRepository registeredClientRepository,
                             CsrfTokenRepository csrfTokenRepository) {
        this.registeredClientRepository = registeredClientRepository;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    @GetMapping("/oauth2/consent")
    public String consent(@RequestParam("client_id") String clientId,
                          @RequestParam(value = "state", required = false) String state,
                          @RequestParam(value = "scope", required = false) String scope,
                          HttpServletRequest request,
                          HttpServletResponse response,
                          Model model) {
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

        CsrfToken csrfToken = csrfToken(request, response);
        model.addAttribute("clientName", client.getClientName());
        model.addAttribute("clientId", clientId);
        model.addAttribute("state", state == null ? "" : state);
        model.addAttribute("scopes", scopeViews);
        model.addAttribute("scopeValue", String.join(" ", requested));
        model.addAttribute("csrfToken", csrfToken.getToken());
        model.addAttribute("csrfParameterName", csrfToken.getParameterName());
        return "oauth2/consent";
    }

    private void applyConsentCsp(HttpServletResponse response, RegisteredClient client) {
        Set<String> formActionSources = new LinkedHashSet<>();
        formActionSources.add("'self'");
        for (String redirectUri : client.getRedirectUris()) {
            String origin = originOf(redirectUri);
            if (origin != null) {
                formActionSources.add(origin);
            }
        }
        response.setHeader("Content-Security-Policy",
                SecurityConfig.contentSecurityPolicy(String.join(" ", formActionSources)));
    }

    private static String originOf(String redirectUri) {
        try {
            URI uri = URI.create(redirectUri);
            String scheme = uri.getScheme();
            String host = uri.getHost();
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

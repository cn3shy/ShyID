package com.shyid.auth.consent;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.service.IdentityScopeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.shyid.common.config.SecurityConfig;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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

    private static final String CONSENT_SCRIPT_HASH =
            "'sha256-zByWMa03mldexODQHWoRbPuv7w7Y6Yj9w6201-vu41g'";

    private static final Map<String, String> SCOPE_LABELS = Map.ofEntries(
            Map.entry("openid", "使用 ShyID 登录"),
            Map.entry("profile:nickname", "昵称 / 显示名"),
            Map.entry("profile:avatar", "头像"),
            Map.entry("email", "邮箱（仅已验证）")
    );

    private final RegisteredClientRepository registeredClientRepository;
    private final AppClientMapper appClientMapper;
    private final AppMapper appMapper;
    private final IdentityScopeService identityScopeService;
    private final CsrfTokenRepository csrfTokenRepository;

    public ConsentController(RegisteredClientRepository registeredClientRepository,
                             AppClientMapper appClientMapper,
                             AppMapper appMapper,
                             IdentityScopeService identityScopeService,
                             CsrfTokenRepository csrfTokenRepository) {
        this.registeredClientRepository = registeredClientRepository;
        this.appClientMapper = appClientMapper;
        this.appMapper = appMapper;
        this.identityScopeService = identityScopeService;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    @GetMapping("/oauth2/consent")
    public String consent(@RequestParam("client_id") String clientId,
                          @RequestParam(value = "state", required = false) String state,
                          @RequestParam(value = "scope", required = false) String scope,
                          @RequestParam(value = "auth_error", required = false) String authError,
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

        App app = appClientMapper.findByClientId(clientId) == null
                ? null : appMapper.selectById(appClientMapper.findByClientId(clientId).appId);

        CsrfToken csrfToken = csrfToken(request, response);
        model.addAttribute("appName", app == null ? client.getClientName() : app.name);
        model.addAttribute("appLogoUrl", app == null ? null : app.logoUrl);
        model.addAttribute("appDescription", app == null ? null : app.description);
        model.addAttribute("scopes", scopeViews);
        model.addAttribute("hasProfile", requested.contains("profile:nickname")
                || requested.contains("profile:avatar"));
        model.addAttribute("hasOther", requested.contains("email"));
        model.addAttribute("clientId", clientId);
        model.addAttribute("state", state == null ? "" : state);
        model.addAttribute("scopes", scopeViews);
        model.addAttribute("scopeValue", String.join(" ", requested));
        model.addAttribute("devChoice", canChooseRole(app));
        model.addAttribute("csrfToken", csrfToken.getToken());
        model.addAttribute("csrfParameterName", csrfToken.getParameterName());
        model.addAttribute("authError", authError == null || authError.isBlank() ? null : authError);
        return "oauth2/consent";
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

    /** 归属应用的全局 Developer 可以在授权页选择本次登录身份。 */
    private boolean canChooseRole(App app) {
        if (app == null) {
            return false;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        return identityScopeService.canChooseRole(app, authentication.getName());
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








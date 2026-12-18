package com.shyid.auth.consent;

import com.shyid.app.service.AppJoinRequestService;
import com.shyid.auth.oidc.OAuthScopeCatalog;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
public class DeviceConsentController {

    private final RegisteredClientRepository registeredClientRepository;
    private final ConsentPageService consentPageService;
    private final CsrfTokenRepository csrfTokenRepository;

    public DeviceConsentController(RegisteredClientRepository registeredClientRepository,
                                   ConsentPageService consentPageService,
                                   CsrfTokenRepository csrfTokenRepository) {
        this.registeredClientRepository = registeredClientRepository;
        this.consentPageService = consentPageService;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    @GetMapping("/oauth2/device-consent")
    public String consent(@RequestParam("client_id") String clientId,
                          @RequestParam("state") String state,
                          @RequestParam("user_code") String userCode,
                          @RequestParam(value = "scope", required = false) String scope,
                          HttpServletRequest request,
                          HttpServletResponse response,
                          Model model) {
        RegisteredClient client = registeredClientRepository.findByClientId(clientId);
        if (client == null) {
            return "redirect:" + "/device?error=invalid_client";
        }
        Set<String> requested = scope == null || scope.isBlank()
                ? client.getScopes()
                : Arrays.stream(scope.trim().split("\\s+"))
                .filter(client.getScopes()::contains)
                .collect(Collectors.toSet());
        List<OAuthScopeCatalog.ScopeDefinition> definitions = OAuthScopeCatalog.definitions()
                .stream().filter(item -> requested.contains(item.code())).toList();
        ConsentPageService.AppInfo app = consentPageService.findApp(clientId);
        CsrfToken csrfToken = csrfToken(request, response);

        model.addAttribute("appName", app == null ? client.getClientName() : app.name());
        model.addAttribute("appDescription", app == null ? null : app.description());
        model.addAttribute("scopes", definitions);
        model.addAttribute("clientId", clientId);
        model.addAttribute("state", state);
        model.addAttribute("userCode", userCode);
        model.addAttribute("scopeValue", String.join(" ", requested));
        model.addAttribute("csrfToken", csrfToken.getToken());
        model.addAttribute("csrfParameterName", csrfToken.getParameterName());
        return "oauth2/device-consent";
    }

    private CsrfToken csrfToken(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken token = csrfTokenRepository.loadToken(request);
        if (token == null) {
            token = csrfTokenRepository.generateToken(request);
            csrfTokenRepository.saveToken(token, request, response);
        }
        return token;
    }
}

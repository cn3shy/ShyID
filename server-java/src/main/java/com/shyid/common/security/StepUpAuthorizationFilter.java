package com.shyid.common.security;

import com.shyid.app.service.ClientAuthenticationPolicyService;
import com.shyid.auth.security.ShyIdAuthenticationDetails;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;

@Component
public class StepUpAuthorizationFilter extends OncePerRequestFilter {

    public static final String REQUIRED_ACR_ATTRIBUTE = "shyid.requiredAcr";
    public static final String STEP_UP_REQUEST_ATTRIBUTE = "shyid.stepUpRequest";
    public static final String STEP_UP_TRIGGERED_AT_ATTRIBUTE = "shyid.stepUpTriggeredAt";

    public static final String ACR_SINGLE_FACTOR = "urn:shyid:acr:single_factor";
    public static final String ACR_MFA = "urn:shyid:acr:mfa";
    public static final String ACR_PHISHING_RESISTANT =
            "urn:shyid:acr:phishing_resistant";

    private final SecurityContextRepository securityContextRepository;
    private final ClientAuthenticationPolicyService clientPolicyService;

    public StepUpAuthorizationFilter(SecurityContextRepository securityContextRepository,
                                     ClientAuthenticationPolicyService clientPolicyService) {
        this.securityContextRepository = securityContextRepository;
        this.clientPolicyService = clientPolicyService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equalsIgnoreCase(request.getMethod())
                || !"/oauth2/authorize".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())
                || !(authentication.getDetails() instanceof ShyIdAuthenticationDetails details)) {
            filterChain.doFilter(request, response);
            return;
        }

        String requiredAcr = requiredAcr(request);
        boolean promptLogin = hasPromptLogin(request);
        HttpSession session = request.getSession(true);
        Long triggeredAt = attributeAsLong(session, STEP_UP_TRIGGERED_AT_ATTRIBUTE);

        boolean promptSatisfied = !promptLogin || triggeredAt == null
                || details.authenticatedAt().toEpochMilli() >= triggeredAt;
        boolean maxAgeSatisfied = maxAgeSatisfied(request, details);
        boolean acrSatisfied = acrSatisfied(requiredAcr, details);
        if (promptSatisfied && maxAgeSatisfied && acrSatisfied) {
            session.removeAttribute(STEP_UP_REQUEST_ATTRIBUTE);
            session.removeAttribute(REQUIRED_ACR_ATTRIBUTE);
            session.removeAttribute(STEP_UP_TRIGGERED_AT_ATTRIBUTE);
            filterChain.doFilter(request, response);
            return;
        }

        session.setAttribute(STEP_UP_REQUEST_ATTRIBUTE, requestKey(request));
        session.setAttribute(STEP_UP_TRIGGERED_AT_ATTRIBUTE, Instant.now().toEpochMilli());
        if (requiredAcr != null) {
            session.setAttribute(REQUIRED_ACR_ATTRIBUTE, requiredAcr);
        }
        SecurityContext empty = SecurityContextHolder.createEmptyContext();
        SecurityContextHolder.setContext(empty);
        securityContextRepository.saveContext(empty, request, response);
        request.removeAttribute("SPRING_SECURITY_CONTEXT");
        filterChain.doFilter(request, response);
    }

    private String requiredAcr(HttpServletRequest request) {
        String clientId = request.getParameter("client_id");
        if (clientId != null && clientPolicyService.requiresMfa(clientId)) {
            return strongerAcr(ACR_MFA, requestedAcr(request));
        }
        return requestedAcr(request);
    }

    private String requestedAcr(HttpServletRequest request) {
        String values = request.getParameter("acr_values");
        if (values == null || values.isBlank()) {
            return null;
        }
        Set<String> requested = Set.copyOf(Arrays.stream(values.trim().split("\\s+"))
                .toList());
        if (requested.contains(ACR_PHISHING_RESISTANT)) {
            return ACR_PHISHING_RESISTANT;
        }
        if (requested.contains(ACR_MFA)) {
            return ACR_MFA;
        }
        if (requested.contains(ACR_SINGLE_FACTOR)) {
            return ACR_SINGLE_FACTOR;
        }
        return null;
    }

    private String strongerAcr(String first, String second) {
        if (ACR_PHISHING_RESISTANT.equals(first) || ACR_PHISHING_RESISTANT.equals(second)) {
            return ACR_PHISHING_RESISTANT;
        }
        return ACR_MFA;
    }

    private boolean acrSatisfied(String requiredAcr, ShyIdAuthenticationDetails details) {
        if (requiredAcr == null || ACR_SINGLE_FACTOR.equals(requiredAcr)) {
            return true;
        }
        if (ACR_PHISHING_RESISTANT.equals(requiredAcr)) {
            return details.isPhishingResistant();
        }
        return details.hasMfa();
    }

    private boolean hasPromptLogin(HttpServletRequest request) {
        String prompt = request.getParameter("prompt");
        return prompt != null && Arrays.asList(prompt.trim().split("\\s+"))
                .contains("login");
    }

    private boolean maxAgeSatisfied(HttpServletRequest request,
                                    ShyIdAuthenticationDetails details) {
        String value = request.getParameter("max_age");
        if (value == null || value.isBlank()) {
            return true;
        }
        try {
            long maxAge = Long.parseLong(value.trim());
            if (maxAge < 0) {
                return false;
            }
            return Instant.now().getEpochSecond()
                    - details.authenticatedAt().getEpochSecond() <= maxAge;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private static Long attributeAsLong(HttpSession session, String name) {
        Object value = session.getAttribute(name);
        return value instanceof Number number ? number.longValue() : null;
    }

    private static String requestKey(HttpServletRequest request) {
        return request.getRequestURI() + "?"
                + (request.getQueryString() == null ? "" : request.getQueryString());
    }
}

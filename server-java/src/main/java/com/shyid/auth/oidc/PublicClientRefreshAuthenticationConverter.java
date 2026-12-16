package com.shyid.auth.oidc;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.web.authentication.AuthenticationConverter;
import org.springframework.util.Assert;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PublicClientRefreshAuthenticationConverter implements AuthenticationConverter {

    private static final String ERROR_URI = "https://datatracker.ietf.org/doc/html/rfc6749#section-5.2";
    private static final String X509_CERTIFICATE_ATTRIBUTE = "jakarta.servlet.request.X509Certificate";

    private final String tokenEndpoint;
    private final String revocationEndpoint;

    public PublicClientRefreshAuthenticationConverter(AuthorizationServerSettings settings) {
        Assert.notNull(settings, "settings cannot be null");
        this.tokenEndpoint = settings.getTokenEndpoint();
        this.revocationEndpoint = settings.getTokenRevocationEndpoint();
    }

    @Override
    public Authentication convert(HttpServletRequest request) {
        Assert.notNull(request, "request cannot be null");
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return null;
        }
        String path = requestPath(request);
        boolean tokenRequest = this.tokenEndpoint.equals(path);
        boolean revocationRequest = this.revocationEndpoint.equals(path);
        if (!tokenRequest && !revocationRequest) {
            return null;
        }

        MultiValueMap<String, String> parameters = getFormParameters(request);
        if (hasClientAuthenticationMaterial(request, parameters)) {
            return null;
        }
        if (tokenRequest) {
            List<String> grantTypes = parameters.get(OAuth2ParameterNames.GRANT_TYPE);
            if (grantTypes == null || grantTypes.isEmpty()
                    || !AuthorizationGrantType.REFRESH_TOKEN.getValue().equals(grantTypes.getFirst())) {
                return null;
            }
            if (grantTypes.size() != 1) {
                throw invalidRequest(OAuth2ParameterNames.GRANT_TYPE);
            }
        }

        List<String> clientIds = parameters.get(OAuth2ParameterNames.CLIENT_ID);
        if (clientIds == null || clientIds.size() != 1 || !StringUtils.hasText(clientIds.getFirst())) {
            throw invalidRequest(OAuth2ParameterNames.CLIENT_ID);
        }
        String clientId = clientIds.getFirst();
        parameters.remove(OAuth2ParameterNames.CLIENT_ID);

        Map<String, Object> additionalParameters = new HashMap<>();
        parameters.forEach((key, values) -> additionalParameters.put(
                key, values.size() == 1 ? values.getFirst() : values.toArray(new String[0])));
        return new OAuth2ClientAuthenticationToken(
                clientId, ClientAuthenticationMethod.NONE, null, additionalParameters);
    }

    private static String requestPath(HttpServletRequest request) {
        String requestUri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (StringUtils.hasText(contextPath) && requestUri.startsWith(contextPath)) {
            return requestUri.substring(contextPath.length());
        }
        return requestUri;
    }

    private static boolean hasClientAuthenticationMaterial(HttpServletRequest request,
                                                           MultiValueMap<String, String> parameters) {
        return StringUtils.hasText(request.getHeader(HttpHeaders.AUTHORIZATION))
                || request.getAttribute(X509_CERTIFICATE_ATTRIBUTE) != null
                || parameters.containsKey(OAuth2ParameterNames.CLIENT_SECRET)
                || parameters.containsKey(OAuth2ParameterNames.CLIENT_ASSERTION)
                || parameters.containsKey(OAuth2ParameterNames.CLIENT_ASSERTION_TYPE);
    }

    private static MultiValueMap<String, String> getFormParameters(HttpServletRequest request) {
        Map<String, String[]> parameterMap = request.getParameterMap();
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        String queryString = StringUtils.hasText(request.getQueryString()) ? request.getQueryString() : "";
        parameterMap.forEach((key, values) -> {
            if (!queryString.contains(key) && values != null) {
                for (String value : values) {
                    parameters.add(key, value);
                }
            }
        });
        return parameters;
    }

    private static OAuth2AuthenticationException invalidRequest(String parameterName) {
        return new OAuth2AuthenticationException(new OAuth2Error(
                OAuth2ErrorCodes.INVALID_REQUEST,
                "OAuth 2.0 Parameter: " + parameterName,
                ERROR_URI));
    }
}

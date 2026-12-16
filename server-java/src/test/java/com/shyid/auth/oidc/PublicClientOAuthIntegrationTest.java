package com.shyid.auth.oidc;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.service.AdminAppService;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MultiValueMap;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("local")
@Transactional
class PublicClientOAuthIntegrationTest {

    private static final String REGISTERED_REDIRECT_URI = "http://127.0.0.1/callback";
    private static final String REDIRECT_URI = "http://127.0.0.1:43123/callback";
    private static final String SCOPE = "openid profile:nickname profile:avatar";

    private MockMvc mockMvc;
    @Autowired
    private WebApplicationContext webApplicationContext;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private UserService userService;
    @Autowired
    private AdminAppService adminAppService;
    @Autowired
    private RegisteredClientRepository registeredClientRepository;
    @Autowired
    private OAuth2AuthorizationConsentService authorizationConsentService;
    @Autowired
    private AuthorizationServerSettings authorizationServerSettings;

    @BeforeEach
    void setUpMockMvc() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void discoveryAdvertisesPublicClientCapabilities() throws Exception {
        MvcResult oidcResult = mockMvc.perform(get("/.well-known/openid-configuration"))
                .andExpect(status().isOk())
                .andReturn();
        String oidcBody = oidcResult.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(JsonPath.<String>read(oidcBody, "$.issuer"))
                .isEqualTo(authorizationServerSettings.getIssuer());
        assertThat(JsonPath.<List<String>>read(oidcBody, "$.token_endpoint_auth_methods_supported"))
                .contains("client_secret_basic", "none");
        assertThat(JsonPath.<List<String>>read(oidcBody, "$.revocation_endpoint_auth_methods_supported"))
                .contains("client_secret_basic", "none");
        assertThat(JsonPath.<List<String>>read(oidcBody, "$.scopes_supported"))
                .containsExactlyInAnyOrder("openid", "profile:nickname", "profile:avatar", "email");
        assertThat(JsonPath.<String>read(oidcBody, "$.revocation_endpoint"))
                .endsWith("/oauth2/revoke");

        MvcResult metadataResult = mockMvc.perform(get("/.well-known/oauth-authorization-server"))
                .andExpect(status().isOk())
                .andReturn();
        String metadataBody = metadataResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<List<String>>read(metadataBody, "$.token_endpoint_auth_methods_supported"))
                .contains("none");
        assertThat(JsonPath.<List<String>>read(metadataBody, "$.revocation_endpoint_auth_methods_supported"))
                .contains("none");
        assertThat(JsonPath.<List<String>>read(metadataBody, "$.scopes_supported"))
                .containsExactlyInAnyOrder("openid", "profile:nickname", "profile:avatar", "email");
    }

    @Test
    void publicClientExchangesCodeAndRotatesRefreshToken() throws Exception {
        TestClient client = createPublicClient();
        String verifier = codeVerifier();
        String nonce = "nonce-" + UUID.randomUUID();
        String state = "state-" + UUID.randomUUID();

        String code = authorize(client, verifier, state, nonce);
        TokenSet tokens = exchangeCode(client, code, verifier);

        JWTClaimsSet claims = SignedJWT.parse(tokens.idToken()).getJWTClaimsSet();
        assertThat(claims.getIssuer()).isEqualTo(authorizationServerSettings.getIssuer());
        assertThat(claims.getSubject()).isEqualTo(client.userId());
        assertThat(claims.getAudience()).containsExactly(client.clientId());
        assertThat(claims.getClaim("nonce")).isEqualTo(nonce);
        assertThat(claims.getClaim("app_id")).isEqualTo(client.appId());
        assertThat(claims.getClaim("preferred_username")).isEqualTo(client.user().getUsername());
        assertThat(claims.getIssueTime()).isNotNull();
        assertThat(claims.getExpirationTime()).isNotNull();

        MvcResult refreshResult = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "refresh_token")
                        .param("client_id", client.clientId())
                        .param("refresh_token", tokens.refreshToken()))
                .andExpect(status().isOk())
                .andReturn();
        String refreshBody = refreshResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String rotatedRefreshToken = JsonPath.read(refreshBody, "$.refresh_token");
        assertThat(JsonPath.<String>read(refreshBody, "$.access_token")).isNotBlank();
        assertThat(rotatedRefreshToken).isNotBlank().isNotEqualTo(tokens.refreshToken());

        assertInvalidGrant(refresh(client, tokens.refreshToken()));
        assertInvalidGrant(refresh(client, rotatedRefreshToken));
    }

    @Test
    void consentFlowCompletesOnceAndShowsFriendlyPageForStaleState() throws Exception {
        TestClient client = createPublicClient();
        RegisteredClient registeredClient = registeredClientRepository.findByClientId(client.clientId());
        OAuth2AuthorizationConsent existingConsent =
                authorizationConsentService.findById(registeredClient.getId(), client.userId());
        if (existingConsent != null) {
            authorizationConsentService.remove(existingConsent);
        }

        String verifier = codeVerifier();
        String state = "consent-client-state-" + UUID.randomUUID();
        UserDetails principal = authenticatedPrincipal(client.user());
        MvcResult authorizeResult = mockMvc.perform(get("/oauth2/authorize")
                        .with(user(principal))
                        .queryParam("response_type", "code")
                        .queryParam("client_id", client.clientId())
                        .queryParam("redirect_uri", REDIRECT_URI)
                        .queryParam("scope", SCOPE)
                        .queryParam("state", state)
                        .queryParam("nonce", "consent-nonce")
                        .queryParam("code_challenge", pkceChallenge(verifier))
                        .queryParam("code_challenge_method", "S256"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String consentLocation = authorizeResult.getResponse().getRedirectedUrl();
        assertThat(consentLocation).isNotNull().contains("/oauth2/consent");
        MultiValueMap<String, String> consentQuery =
                UriComponentsBuilder.fromUri(URI.create(consentLocation)).build().getQueryParams();
        String consentState = URLDecoder.decode(
                consentQuery.getFirst("state"), StandardCharsets.UTF_8);
        assertThat(consentState).isNotBlank();

        MvcResult firstSubmit = mockMvc.perform(post("/oauth2/authorize")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("client_id", client.clientId())
                        .param("state", consentState)
                        .param("scope", "openid")
                        .param("scope", "profile:nickname")
                        .param("scope", "profile:avatar"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String callbackLocation = firstSubmit.getResponse().getRedirectedUrl();
        assertThat(callbackLocation).isNotNull().startsWith(REDIRECT_URI);
        MultiValueMap<String, String> callbackQuery =
                UriComponentsBuilder.fromUri(URI.create(callbackLocation)).build().getQueryParams();
        assertThat(callbackQuery.getFirst("state")).isEqualTo(state);
        assertThat(callbackQuery.getFirst("code")).isNotBlank();

        MvcResult secondSubmit = mockMvc.perform(post("/oauth2/authorize")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("client_id", client.clientId())
                        .param("state", consentState)
                        .param("scope", "openid")
                        .param("scope", "profile:nickname")
                        .param("scope", "profile:avatar"))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(secondSubmit.getResponse().getContentType()).contains("text/html");
        assertThat(secondSubmit.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("停靠请求已失效");
    }

    @Test
    void publicClientRevokesRefreshAndAccessTokensWithoutSecret() throws Exception {
        TestClient client = createPublicClient();
        TokenSet tokens = issueTokens(client);

        MvcResult userInfoResult = mockMvc.perform(get("/userinfo")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(JsonPath.<String>read(
                userInfoResult.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.sub"))
                .isEqualTo(client.userId());

        mockMvc.perform(post("/oauth2/revoke")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("client_id", client.clientId())
                        .param("token", tokens.refreshToken())
                        .param("token_type_hint", "refresh_token"))
                .andExpect(status().isOk());
        assertInvalidGrant(refresh(client, tokens.refreshToken()));

        mockMvc.perform(post("/oauth2/revoke")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("client_id", client.clientId())
                        .param("token", tokens.accessToken())
                        .param("token_type_hint", "access_token"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/userinfo")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicClientCannotRevokeAnotherClientsToken() throws Exception {
        TestClient owner = createPublicClient();
        TestClient other = createPublicClient();
        TokenSet tokens = issueTokens(owner);

        MvcResult revokeResult = mockMvc.perform(post("/oauth2/revoke")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("client_id", other.clientId())
                        .param("token", tokens.refreshToken())
                        .param("token_type_hint", "refresh_token"))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(JsonPath.<String>read(
                revokeResult.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error"))
                .isEqualTo("invalid_client");

        MvcResult refreshResult = refresh(owner, tokens.refreshToken());
        assertThat(refreshResult.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void confidentialClientStillRequiresSecret() throws Exception {
        TestClient owner = createPublicClient();
        ClientResponse webClient = adminAppService.createClient(
                owner.appId(),
                new CreateClientRequest("Web client", "WEB",
                        List.of(REGISTERED_REDIRECT_URI), List.of("openid")),
                owner.userId());

        MvcResult result = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "refresh_token")
                        .param("client_id", webClient.clientId())
                        .param("refresh_token", "not-a-token"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        assertThat(JsonPath.<String>read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error"))
                .isEqualTo("invalid_client");
    }

    private TestClient createPublicClient() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String userId = UUID.randomUUID().toString();
        String appId = "test-" + suffix;
        Instant now = Instant.now();
        User user = new User();
        user.setId(userId);
        user.setUsername("tester" + suffix);
        user.setDisplayName("Test User");
        user.setMustChangePassword(false);
        user.setEmailVerified(false);
        user.setRole("USER");
        user.setStatus("ACTIVE");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);

        adminAppService.createApp(
                new CreateAppRequest(appId, "Test App", null, null, null, true), userId, false);
        ClientResponse client = adminAppService.createClient(
                appId,
                new CreateClientRequest("Desktop client", "PUBLIC",
                        List.of(REGISTERED_REDIRECT_URI),
                        List.of("openid", "profile:nickname", "profile:avatar")),
                userId);
        RegisteredClient registeredClient = registeredClientRepository.findByClientId(client.clientId());
        assertThat(registeredClient).isNotNull();
        authorizationConsentService.save(OAuth2AuthorizationConsent
                .withId(registeredClient.getId(), userId)
                .scope("openid")
                .scope("profile:nickname")
                .scope("profile:avatar")
                .build());
        return new TestClient(userId, appId, client.clientId(), user);
    }

    private TokenSet issueTokens(TestClient client) throws Exception {
        String verifier = codeVerifier();
        String code = authorize(client, verifier, "state-" + UUID.randomUUID(), "nonce-" + UUID.randomUUID());
        return exchangeCode(client, code, verifier);
    }

    private String authorize(TestClient client, String verifier, String state, String nonce) throws Exception {
        UserDetails principal = authenticatedPrincipal(client.user());
        MvcResult result = mockMvc.perform(get("/oauth2/authorize")
                        .with(user(principal))
                        .queryParam("response_type", "code")
                        .queryParam("client_id", client.clientId())
                        .queryParam("redirect_uri", REDIRECT_URI)
                        .queryParam("scope", SCOPE)
                        .queryParam("state", state)
                        .queryParam("nonce", nonce)
                        .queryParam("code_challenge", pkceChallenge(verifier))
                        .queryParam("code_challenge_method", "S256"))
                .andReturn();
        assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(302);
        String location = result.getResponse().getRedirectedUrl();
        assertThat(location).isNotNull().startsWith(REDIRECT_URI);
        MultiValueMap<String, String> query =
                UriComponentsBuilder.fromUri(URI.create(location)).build().getQueryParams();
        assertThat(query.getFirst("state")).isEqualTo(state);
        String code = query.getFirst("code");
        assertThat(code).isNotBlank();
        return code;
    }

    private UserDetails authenticatedPrincipal(User user) {
        UserDetails basePrincipal = userService.toSecurityUser(user);
        List<GrantedAuthority> authorities = new ArrayList<>(basePrincipal.getAuthorities());
        authorities.add(FactorGrantedAuthority
                .withAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY)
                .issuedAt(Instant.now())
                .build());
        return org.springframework.security.core.userdetails.User
                .withUsername(basePrincipal.getUsername())
                .password(basePrincipal.getPassword())
                .authorities(authorities)
                .build();
    }

    private TokenSet exchangeCode(TestClient client, String code, String verifier) throws Exception {
        MvcResult result = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("client_id", client.clientId())
                        .param("code_verifier", verifier))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new TokenSet(
                JsonPath.read(body, "$.access_token"),
                JsonPath.read(body, "$.refresh_token"),
                JsonPath.read(body, "$.id_token"));
    }

    private MvcResult refresh(TestClient client, String refreshToken) throws Exception {
        return mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "refresh_token")
                        .param("client_id", client.clientId())
                        .param("refresh_token", refreshToken))
                .andReturn();
    }

    private void assertInvalidGrant(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(JsonPath.<String>read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error"))
                .isEqualTo("invalid_grant");
    }

    private static String codeVerifier() {
        return (UUID.randomUUID().toString() + UUID.randomUUID().toString()).replace("-", "");
    }

    private static String pkceChallenge(String verifier) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(digest.digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }

    private record TestClient(String userId, String appId, String clientId, User user) {
    }

    private record TokenSet(String accessToken, String refreshToken, String idToken) {
    }
}

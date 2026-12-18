package com.shyid.auth.passkey.service;

import com.shyid.auth.dto.LoginResponse;
import com.shyid.auth.mfa.service.MfaService;
import com.shyid.auth.security.AuthenticationPolicyService;
import com.shyid.auth.passkey.dto.PasskeyCredentialRequest;
import com.shyid.auth.passkey.dto.PasskeyLoginRequest;
import com.shyid.auth.passkey.dto.PasskeyRegistrationRequest;
import com.shyid.auth.passkey.dto.PasskeyResponse;
import com.shyid.auth.service.AuthService;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.identity.mapper.UserIdentityMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserStatus;
import com.shyid.user.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.webauthn.api.AuthenticatorAssertionResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorAttestationResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorTransport;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.api.PublicKeyCredential;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRequestOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialType;
import org.springframework.security.web.webauthn.authentication.HttpSessionPublicKeyCredentialRequestOptionsRepository;
import org.springframework.security.web.webauthn.management.ImmutablePublicKeyCredentialCreationOptionsRequest;
import org.springframework.security.web.webauthn.management.ImmutablePublicKeyCredentialRequestOptionsRequest;
import org.springframework.security.web.webauthn.management.ImmutableRelyingPartyRegistrationRequest;
import org.springframework.security.web.webauthn.management.RelyingPartyAuthenticationRequest;
import org.springframework.security.web.webauthn.management.RelyingPartyPublicKey;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.security.web.webauthn.management.WebAuthnRelyingPartyOperations;
import org.springframework.security.web.webauthn.registration.HttpSessionPublicKeyCredentialCreationOptionsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class PasskeyService {

    private static final String CREATION_OPTIONS_ATTRIBUTE =
            "shyid.webauthn.creation.options";
    private static final String REQUEST_OPTIONS_ATTRIBUTE =
            "shyid.webauthn.request.options";

    private final WebAuthnRelyingPartyOperations relyingParty;
    private final UserCredentialRepository credentialRepository;
    private final HttpSessionPublicKeyCredentialCreationOptionsRepository creationOptions;
    private final HttpSessionPublicKeyCredentialRequestOptionsRepository requestOptions;
    private final UserService userService;
    private final MfaService mfaService;
    private final UserIdentityMapper identityMapper;
    private final AuthService authService;
    private final AuditService auditService;
    private final AuthenticationPolicyService policyService;

    public PasskeyService(WebAuthnRelyingPartyOperations relyingParty,
                          UserCredentialRepository credentialRepository,
                          HttpSessionPublicKeyCredentialCreationOptionsRepository creationOptions,
                          HttpSessionPublicKeyCredentialRequestOptionsRepository requestOptions,
                          UserService userService,
                          MfaService mfaService,
                          UserIdentityMapper identityMapper,
                          AuthService authService,
                          AuditService auditService,
                          AuthenticationPolicyService policyService) {
        this.relyingParty = relyingParty;
        this.credentialRepository = credentialRepository;
        this.creationOptions = creationOptions;
        this.requestOptions = requestOptions;
        this.userService = userService;
        this.mfaService = mfaService;
        this.identityMapper = identityMapper;
        this.authService = authService;
        this.auditService = auditService;
        this.policyService = policyService;
    }

    public List<PasskeyResponse> list(String userId) {
        return credentialRepository.findByUserId(userBytes(userId)).stream()
                .map(this::toResponse)
                .toList();
    }

    public PublicKeyCredentialCreationOptions startRegistration(
            String userId, HttpServletRequest request, HttpServletResponse response) {
        User user = requireActive(userId);
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                userService.toSecurityUser(user), null,
                userService.toSecurityUser(user).getAuthorities());
        PublicKeyCredentialCreationOptions options =
                relyingParty.createPublicKeyCredentialCreationOptions(
                        new ImmutablePublicKeyCredentialCreationOptionsRequest(authentication));
        creationOptions.save(request, response, options);
        return options;
    }

    public PasskeyResponse completeRegistration(String userId,
                                                PasskeyRegistrationRequest request,
                                                HttpServletRequest servletRequest) {
        requireActive(userId);
        PublicKeyCredentialCreationOptions options = creationOptions.load(servletRequest);
        if (options == null) {
            throw failed("Passkey 注册会话已过期，请重新开始。");
        }
        if (!userBytes(userId).equals(options.getUser().getId())) {
            throw failed("Passkey 注册会话与当前账号不匹配。");
        }
        try {
            ParsedCredential parsed = parseCredential(request.credential());
            if (parsed.attestationResponse() == null) {
                throw new IllegalArgumentException("registration response is missing");
            }
            PublicKeyCredential<AuthenticatorAttestationResponse> credential =
                    PublicKeyCredential.<AuthenticatorAttestationResponse>builder()
                            .id(request.credential().id())
                            .type(PublicKeyCredentialType.PUBLIC_KEY)
                            .rawId(Bytes.fromBase64(request.credential().rawId()))
                            .response(parsed.attestationResponse())
                            .build();
            CredentialRecord record = relyingParty.registerCredential(
                    new ImmutableRelyingPartyRegistrationRequest(options,
                            new RelyingPartyPublicKey(credential, request.label().trim())));
            servletRequest.getSession(false).removeAttribute(CREATION_OPTIONS_ATTRIBUTE);
            auditService.record(userId, "passkey.registered", "USER_CREDENTIAL",
                    record.getCredentialId().toBase64UrlString(),
                    java.util.Map.of("label", request.label().trim()), null);
            return toResponse(record);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw failed("Passkey 注册没有通过验证，请重试。");
        }
    }

    @Transactional
    public void remove(String userId, String credentialId, HttpServletRequest request) {
        Bytes id;
        try {
            id = Bytes.fromBase64(credentialId);
        } catch (RuntimeException exception) {
            throw new ApiException(HttpStatus.NOT_FOUND, "passkey_not_found",
                    "没有找到这个 Passkey。");
        }
        CredentialRecord record = credentialRepository.findByCredentialId(id);
        if (record == null || !userBytes(userId).equals(record.getUserEntityUserId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "passkey_not_found",
                    "没有找到这个 Passkey。");
        }
        User user = requireActive(userId);
        boolean hasPassword = user.getPasswordHash() != null
                && !user.getPasswordHash().isBlank();
        long passkeys = credentialRepository.findByUserId(userBytes(userId)).size();
        long identities = identityMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.shyid.identity.model.UserIdentity>()
                        .eq("user_id", userId));
        if (!hasPassword && !mfaService.isEnabled(userId) && identities == 0 && passkeys <= 1) {
            throw new ApiException(HttpStatus.CONFLICT, "last_login_method",
                    "移除前请先设置密码或保留其他登录方式。");
        }
        credentialRepository.delete(id);
        auditService.record(userId, "passkey.removed", "USER_CREDENTIAL",
                credentialId, null, null);
    }

    public PublicKeyCredentialRequestOptions startLogin(HttpServletRequest request,
                                                        HttpServletResponse response) {
        requireLoginEnabled();
        Authentication anonymous = new AnonymousAuthenticationToken("shyid-passkey",
                "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        PublicKeyCredentialRequestOptions options =
                relyingParty.createCredentialRequestOptions(
                        new ImmutablePublicKeyCredentialRequestOptionsRequest(anonymous));
        requestOptions.save(request, response, options);
        return options;
    }

    public LoginResponse completeLogin(PasskeyLoginRequest request,
                                       HttpServletRequest servletRequest,
                                       HttpServletResponse servletResponse) {
        requireLoginEnabled();
        PublicKeyCredentialRequestOptions options = requestOptions.load(servletRequest);
        if (options == null) {
            throw failed("Passkey 登录会话已过期，请重新开始。");
        }
        try {
            ParsedCredential parsed = parseCredential(request.credential());
            if (parsed.assertionResponse() == null) {
                throw new IllegalArgumentException("assertion response is missing");
            }
            PublicKeyCredential<AuthenticatorAssertionResponse> credential =
                    PublicKeyCredential.<AuthenticatorAssertionResponse>builder()
                            .id(request.credential().id())
                            .type(PublicKeyCredentialType.PUBLIC_KEY)
                            .rawId(Bytes.fromBase64(request.credential().rawId()))
                            .response(parsed.assertionResponse())
                            .build();
            var entity = relyingParty.authenticate(
                    new RelyingPartyAuthenticationRequest(options, credential));
            String userId = new String(entity.getId().getBytes(), StandardCharsets.UTF_8);
            User user = requireActive(userId);
            servletRequest.getSession(false).removeAttribute(REQUEST_OPTIONS_ATTRIBUTE);
            return authService.completePasskeySession(user,
                    servletRequest, servletResponse);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw failed("Passkey 验证失败，请重试。");
        }
    }

    private ParsedCredential parseCredential(PasskeyCredentialRequest input) {
        if (!"public-key".equals(input.type())) {
            throw new IllegalArgumentException("unsupported credential type");
        }
        PasskeyCredentialRequest.PasskeyResponseData response = input.response();
        if (response == null || response.clientDataJSON() == null
                || response.clientDataJSON().isBlank()) {
            throw new IllegalArgumentException("client data is missing");
        }
        AuthenticatorAttestationResponse attestation = null;
        AuthenticatorAssertionResponse assertion = null;
        if (response.attestationObject() != null && !response.attestationObject().isBlank()) {
            List<String> transports = response.transports() == null
                    ? List.of() : response.transports();
            attestation = AuthenticatorAttestationResponse.builder()
                    .attestationObject(Bytes.fromBase64(response.attestationObject()))
                    .clientDataJSON(Bytes.fromBase64(response.clientDataJSON()))
                    .transports(transports.stream().map(this::transport).toList())
                    .build();
        } else {
            assertion = AuthenticatorAssertionResponse.builder()
                    .authenticatorData(Bytes.fromBase64(response.authenticatorData()))
                    .clientDataJSON(Bytes.fromBase64(response.clientDataJSON()))
                    .signature(Bytes.fromBase64(response.signature()))
                    .userHandle(response.userHandle() == null || response.userHandle().isBlank()
                            ? null : Bytes.fromBase64(response.userHandle()))
                    .build();
        }
        return new ParsedCredential(attestation, assertion);
    }

    private AuthenticatorTransport transport(String value) {
        try {
            return AuthenticatorTransport.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return AuthenticatorTransport.INTERNAL;
        }
    }

    private PasskeyResponse toResponse(CredentialRecord record) {
        return new PasskeyResponse(
                record.getCredentialId().toBase64UrlString(),
                record.getLabel() == null ? "Passkey" : record.getLabel(),
                record.getTransports().stream().map(AuthenticatorTransport::getValue).toList(),
                record.getCreated(),
                record.getLastUsed(),
                record.isBackupEligible(),
                record.isBackupState());
    }

    private User requireActive(String userId) {
        User user = userService.findById(userId);
        if (user == null || !UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "account_disabled",
                    "账号不存在或已停用。");
        }
        return user;
    }

    private Bytes userBytes(String userId) {
        return new Bytes(userId.getBytes(StandardCharsets.UTF_8));
    }

    private ApiException failed(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "passkey_failed", message);
    }

    private void requireLoginEnabled() {
        if (!policyService.passkeyLoginEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "passkey_login_disabled",
                    "管理员已关闭 Passkey 登录。");
        }
    }

    private record ParsedCredential(
            AuthenticatorAttestationResponse attestationResponse,
            AuthenticatorAssertionResponse assertionResponse
    ) {
    }
}

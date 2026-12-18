package com.shyid.auth.passkey.controller;

import com.shyid.auth.dto.LoginResponse;
import com.shyid.auth.passkey.dto.PasskeyLoginRequest;
import com.shyid.auth.passkey.dto.PasskeyRegistrationRequest;
import com.shyid.auth.passkey.dto.PasskeyResponse;
import com.shyid.auth.passkey.service.PasskeyService;
import com.shyid.common.security.RecentAuthenticationGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRequestOptions;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class PasskeyController {

    private final PasskeyService passkeyService;
    private final RecentAuthenticationGuard recentAuthenticationGuard;

    public PasskeyController(PasskeyService passkeyService,
                             RecentAuthenticationGuard recentAuthenticationGuard) {
        this.passkeyService = passkeyService;
        this.recentAuthenticationGuard = recentAuthenticationGuard;
    }

    @GetMapping("/api/v1/me/passkeys")
    public List<PasskeyResponse> list(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {
        return passkeyService.list(principal.getUsername());
    }

    @PostMapping("/api/v1/me/passkeys/options")
    public PublicKeyCredentialCreationOptions registrationOptions(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            HttpServletRequest request,
            HttpServletResponse response) {
        return passkeyService.startRegistration(principal.getUsername(), request, response);
    }

    @PostMapping("/api/v1/me/passkeys")
    public PasskeyResponse register(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @Valid @RequestBody PasskeyRegistrationRequest request,
            HttpServletRequest servletRequest) {
        return passkeyService.completeRegistration(principal.getUsername(), request,
                servletRequest);
    }

    @DeleteMapping("/api/v1/me/passkeys/{credentialId}")
    public ResponseEntity<Void> remove(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String credentialId,
            HttpServletRequest request) {
        recentAuthenticationGuard.require(request);
        passkeyService.remove(principal.getUsername(), credentialId, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/v1/auth/passkey/options")
    public PublicKeyCredentialRequestOptions loginOptions(HttpServletRequest request,
                                                          HttpServletResponse response) {
        return passkeyService.startLogin(request, response);
    }

    @PostMapping("/api/v1/auth/passkey/login")
    public LoginResponse login(@Valid @RequestBody PasskeyLoginRequest request,
                               HttpServletRequest servletRequest,
                               HttpServletResponse servletResponse) {
        return passkeyService.completeLogin(request, servletRequest, servletResponse);
    }
}

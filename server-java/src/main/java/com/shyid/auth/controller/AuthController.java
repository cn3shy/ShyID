package com.shyid.auth.controller;

import com.shyid.auth.dto.AuthConfigResponse;
import com.shyid.auth.dto.ChangePasswordRequest;
import com.shyid.auth.dto.LoginRequest;
import com.shyid.auth.dto.LoginResponse;
import com.shyid.auth.dto.MeResponse;
import com.shyid.auth.dto.MfaEnrollmentCompleteRequest;
import com.shyid.auth.dto.MfaLoginResponse;
import com.shyid.auth.dto.MfaTicketRequest;
import com.shyid.auth.dto.RegisterRequest;
import com.shyid.auth.dto.UpdateProfileRequest;
import com.shyid.auth.mfa.dto.MfaSetupResponse;
import com.shyid.auth.security.AuthenticationPolicyService;
import com.shyid.auth.service.AuthService;
import com.shyid.common.crypto.HashUtil;
import com.shyid.user.dto.RegisterResponse;
import com.shyid.user.service.AvatarService;
import com.shyid.user.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;
    private final AvatarService avatarService;
    private final AuthenticationPolicyService policyService;

    public AuthController(AuthService authService, UserService userService,
                          AvatarService avatarService,
                          AuthenticationPolicyService policyService) {
        this.authService = authService;
        this.userService = userService;
        this.avatarService = avatarService;
        this.policyService = policyService;
    }

    @GetMapping("/auth/config")
    public AuthConfigResponse config() {
        return new AuthConfigResponse(policyService.passkeyLoginEnabled());
    }

    @PostMapping("/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request,
                               HttpServletRequest httpRequest,
                               HttpServletResponse httpResponse) {
        return authService.login(request, httpRequest, httpResponse);
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        authService.logout(request, response);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/register")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request,
                                                     HttpServletRequest httpRequest) {
        String ipHash = HashUtil.sha256Hex(httpRequest.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(userService.register(request, ipHash));
    }

    @PostMapping("/auth/mfa/enrollment/setup")
    public MfaSetupResponse setupForcedEnrollment(
            @Valid @RequestBody MfaTicketRequest request) {
        return authService.setupForcedEnrollment(request.mfaTicket());
    }

    @PostMapping("/auth/mfa/enrollment/complete")
    public MfaLoginResponse completeForcedEnrollment(
            @Valid @RequestBody MfaEnrollmentCompleteRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        return authService.completeForcedEnrollment(request.mfaTicket(), request.code(),
                httpRequest, httpResponse);
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {
        return authService.me(principal.getUsername());
    }

    @PatchMapping("/me")
    public MeResponse updateMe(@AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
                               @Valid @RequestBody UpdateProfileRequest request,
                               HttpServletRequest httpRequest) {
        String ipHash = HashUtil.sha256Hex(httpRequest.getRemoteAddr());
        return userService.updateProfile(principal.getUsername(), request, ipHash);
    }

    @PostMapping("/me/avatar")
    public ResponseEntity<Void> uploadAvatar(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @RequestParam("file") MultipartFile file) {
        avatarService.update(principal.getUsername(), file);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
                                               @Valid @RequestBody ChangePasswordRequest request,
                                               HttpServletRequest httpRequest) {
        authService.changePassword(principal.getUsername(), request, httpRequest);
        return ResponseEntity.noContent().build();
    }
}

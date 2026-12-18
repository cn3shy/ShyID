package com.shyid.account.controller;

import com.shyid.account.dto.AccountResult;
import com.shyid.account.dto.EmailChangeRequest;
import com.shyid.account.dto.EmailTokenRequest;
import com.shyid.account.dto.EmailVerificationResponse;
import com.shyid.account.dto.ForgotPasswordRequest;
import com.shyid.account.dto.ResetPasswordRequest;
import com.shyid.account.dto.SetPasswordRequest;
import com.shyid.account.service.AccountSecurityService;
import com.shyid.auth.dto.MeResponse;
import com.shyid.common.crypto.HashUtil;
import com.shyid.common.security.RecentAuthenticationGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AccountSecurityController {

    private final AccountSecurityService accountSecurityService;
    private final RecentAuthenticationGuard recentAuthenticationGuard;

    public AccountSecurityController(AccountSecurityService accountSecurityService,
                                     RecentAuthenticationGuard recentAuthenticationGuard) {
        this.accountSecurityService = accountSecurityService;
        this.recentAuthenticationGuard = recentAuthenticationGuard;
    }

    @PostMapping("/me/email/verification")
    public MeResponse requestEmailVerification(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @Valid @RequestBody EmailChangeRequest request,
            HttpServletRequest httpRequest) {
        return accountSecurityService.requestEmailChange(principal.getUsername(),
                request.email(), ipHash(httpRequest));
    }

    @PostMapping("/auth/email/confirm")
    public EmailVerificationResponse confirmEmail(
            @Valid @RequestBody EmailTokenRequest request,
            HttpServletRequest httpRequest) {
        return accountSecurityService.confirmEmail(request.token(), ipHash(httpRequest));
    }

    @PostMapping("/auth/password/forgot")
    public AccountResult forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        accountSecurityService.requestPasswordReset(request.email(), ipHash(httpRequest));
        return new AccountResult(true, "如果该邮箱已验证，重置邮件会很快送达。");
    }

    @PostMapping("/auth/password/reset")
    public ResponseEntity<Void> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request,
            HttpServletRequest httpRequest) {
        accountSecurityService.resetPassword(request.token(), request.newPassword(),
                ipHash(httpRequest));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/password/set")
    public MeResponse setPassword(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @Valid @RequestBody SetPasswordRequest request,
            HttpServletRequest httpRequest) {
        recentAuthenticationGuard.require(httpRequest);
        return accountSecurityService.setPassword(principal.getUsername(),
                request.newPassword(), ipHash(httpRequest));
    }

    private static String ipHash(HttpServletRequest request) {
        return HashUtil.sha256Hex(request.getRemoteAddr() == null
                ? "unknown" : request.getRemoteAddr());
    }
}

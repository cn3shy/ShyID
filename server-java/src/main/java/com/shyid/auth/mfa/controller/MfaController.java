package com.shyid.auth.mfa.controller;

import com.shyid.auth.mfa.dto.MfaDisableRequest;
import com.shyid.auth.mfa.dto.MfaEnableRequest;
import com.shyid.auth.mfa.dto.MfaEnableResponse;
import com.shyid.auth.mfa.dto.MfaSetupResponse;
import com.shyid.auth.mfa.dto.MfaStatusResponse;
import com.shyid.auth.mfa.service.MfaService;
import com.shyid.common.crypto.HashUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/me/mfa")
public class MfaController {

    private final MfaService mfaService;

    public MfaController(MfaService mfaService) {
        this.mfaService = mfaService;
    }

    @GetMapping
    public MfaStatusResponse status(
            @AuthenticationPrincipal User principal) {
        return new MfaStatusResponse(mfaService.isEnabled(principal.getUsername()));
    }

    @PostMapping("/setup")
    public MfaSetupResponse setup(@AuthenticationPrincipal User principal) {
        return mfaService.setup(principal.getUsername());
    }

    @PostMapping("/enable")
    public MfaEnableResponse enable(@AuthenticationPrincipal User principal,
                                    @Valid @RequestBody MfaEnableRequest request) {
        List<String> recoveryCodes = mfaService.enable(principal.getUsername(), request.code());
        return new MfaEnableResponse(recoveryCodes);
    }

    @DeleteMapping
    public ResponseEntity<Void> disable(@AuthenticationPrincipal User principal,
                                        @Valid @RequestBody MfaDisableRequest request,
                                        HttpServletRequest httpRequest) {
        String ipHash = HashUtil.sha256Hex(httpRequest.getRemoteAddr());
        mfaService.disable(principal.getUsername(), request.password(), request.code(), ipHash);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/recovery-codes")
    public MfaEnableResponse regenerateRecoveryCodes(
            @AuthenticationPrincipal User principal,
            @Valid @RequestBody MfaEnableRequest request) {
        List<String> recoveryCodes =
                mfaService.regenerateRecoveryCodes(principal.getUsername(), request.code());
        return new MfaEnableResponse(recoveryCodes);
    }
}

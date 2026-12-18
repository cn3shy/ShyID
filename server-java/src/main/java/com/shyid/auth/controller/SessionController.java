package com.shyid.auth.controller;

import com.shyid.auth.dto.SessionResponse;
import com.shyid.auth.service.UnifiedLogoutService;
import com.shyid.auth.service.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sessions")
public class SessionController {

    private final SessionService sessionService;
    private final UnifiedLogoutService unifiedLogoutService;

    public SessionController(SessionService sessionService,
                             UnifiedLogoutService unifiedLogoutService) {
        this.sessionService = sessionService;
        this.unifiedLogoutService = unifiedLogoutService;
    }

    @GetMapping
    public List<SessionResponse> list(@AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
                                      HttpServletRequest request) {
        return sessionService.list(principal.getUsername(), request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
                                       @PathVariable String id,
                                       HttpServletRequest request) {
        sessionService.revoke(principal.getUsername(), id, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/revoke-all")
    public ResponseEntity<Void> revokeAll(@AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
                                          HttpServletRequest request) {
        sessionService.revokeOthers(principal.getUsername(), request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {
        unifiedLogoutService.logoutAll(principal.getUsername(), "user_action");
        return ResponseEntity.noContent().build();
    }
}

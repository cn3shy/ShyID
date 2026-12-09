package com.shyid.auth.controller;

import com.shyid.auth.dto.SessionResponse;
import com.shyid.auth.security.ShyIdUserPrincipal;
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

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @GetMapping
    public List<SessionResponse> list(@AuthenticationPrincipal ShyIdUserPrincipal principal,
                                      HttpServletRequest request) {
        return sessionService.list(principal.getId(), request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal ShyIdUserPrincipal principal,
                                       @PathVariable String id,
                                       HttpServletRequest request) {
        sessionService.revoke(principal.getId(), id, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/revoke-all")
    public ResponseEntity<Void> revokeAll(@AuthenticationPrincipal ShyIdUserPrincipal principal,
                                          HttpServletRequest request) {
        sessionService.revokeOthers(principal.getId(), request);
        return ResponseEntity.noContent().build();
    }
}

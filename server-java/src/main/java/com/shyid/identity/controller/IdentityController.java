package com.shyid.identity.controller;

import com.shyid.identity.model.UserIdentity;
import com.shyid.identity.service.InboundAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Inbound third-party login (design 4.5). start/callback are anonymous
 * browser redirects; identity binding requires a session.
 */
@RestController
public class IdentityController {

    private final InboundAuthService inboundAuthService;

    public IdentityController(InboundAuthService inboundAuthService) {
        this.inboundAuthService = inboundAuthService;
    }

    @GetMapping("/api/v1/auth/providers")
    public List<Map<String, String>> providers() {
        return inboundAuthService.availableProviders().stream()
                .map(entry -> Map.of("id", entry.getKey(), "displayName", entry.getValue()))
                .toList();
    }

    @GetMapping("/api/v1/auth/{provider}/start")
    public ResponseEntity<Void> start(@PathVariable String provider,
                                      @RequestParam(defaultValue = "login") String intent,
                                      @AuthenticationPrincipal User principal,
                                      HttpServletRequest request) {
        String bindUserId = principal == null ? null : principal.getUsername();
        String url = inboundAuthService.start(provider, intent, bindUserId);
        return ResponseEntity.status(HttpStatus.FOUND)
                .header("Location", url)
                .build();
    }

    @GetMapping("/api/v1/auth/{provider}/callback")
    public ResponseEntity<Void> callback(@PathVariable String provider,
                                         @RequestParam(required = false) String code,
                                         @RequestParam(required = false) String state,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        String target = inboundAuthService.complete(provider, code, state, request, response);
        return ResponseEntity.status(HttpStatus.FOUND)
                .header("Location", target)
                .build();
    }

    @GetMapping("/api/v1/me/identities")
    public List<IdentityItem> myIdentities(@AuthenticationPrincipal User principal) {
        return inboundAuthService.listMine(principal.getUsername()).stream()
                .map(identity -> new IdentityItem(identity.getId(), identity.getProvider(),
                        identity.getDisplayName(), identity.getAvatarUrl(),
                        identity.getCreatedAt().toString()))
                .toList();
    }

    @DeleteMapping("/api/v1/me/identities/{identityId}")
    public ResponseEntity<Void> unlink(@AuthenticationPrincipal User principal,
                                       @PathVariable long identityId) {
        inboundAuthService.unlink(principal.getUsername(), identityId);
        return ResponseEntity.noContent().build();
    }

    public record IdentityItem(long id, String provider, String displayName,
                               String avatarUrl, String createdAt) {
    }
}
